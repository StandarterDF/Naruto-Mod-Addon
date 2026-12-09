# AGENTS.md — Naruto Mod Addon (Minecraft 1.20.1 / Forge)

Это **аддон `narutoaddon`**, который переносит контент форка `StandarterDF/Naruto-Mod` 1.11.0 поверх официального
`NarutoMod-1.20-1.8.1`. Аддон **не содержит кода Sekwah**: базовый мод подключается как jar
(`libs/NarutoMod-1.20-1.8.1-deobf.jar`, `implementation fg.deobf(files(...))` в `build.gradle`), sekclib —
`com.sekwah:sekclib-forge:1.0.2-SNAPSHOT`. Цель — паритет поведения форка 1.11.0 поверх базы 1.8.1.
`origin` — форк `StandarterDF/Naruto-Mod` (пушим туда). Оригинал 1.7.10 лежит в `upstream/release-forge-1-7-10` —
читать при портировании.

Это **карта проекта, а не энциклопедия**: здесь «где что лежит» и правила работы. Числа техник, точные
механики, история решений и грабли — в **[`notes/README.md`](notes/README.md)** (открывать по теме, не
целиком). Вики — в `docs/`, но агент её **не правит** (см. правило про `docs/` ниже).

## Доска задач и Kanban MCP — сначала ищем там

Актуальный список работ ведётся в **Kanban MCP**: проект `narutomod-addon`,
адрес `http://127.0.0.1:34535/mcp?project=narutomod-addon`. Используй инструменты MCP
(в этом harness они называются `kanban_*`: `kanban_list_tasks`, `kanban_get_task`,
`kanban_code`, `kanban_notes`…), **не REST API**.

Kanban — это не только список задач. В нём три слоя, которые заменяют «порылся в файлах
и что-то предположил»:

| Слой | Что внутри (на 30.11.2026) | Зачем |
| --- | --- | --- |
| **Карточки задач** | ~344 карточки: симптом, причина, что сделано, критерии, комментарии, коммиты | «почему так», «что уже пробовали», границы правки |
| **Карта проекта (`notes`)** | 167 заметок в 38 модулях и 21 папке: системы, техники, миксины, события, мир, журнал | «что это за система и где она живёт» без чтения кода |
| **Индекс кода (`code`)** | 923 файла, 13 268 символов, рёбра import/calls/inherits | «где именно» с точными диапазонами строк, без чтения тела файлов |

### 1. Порядок поиска (жёсткое правило)

Любой вопрос «где это», «как работает», «почему так», «что не так» начинается с Kanban,
а не с `grep`/`search`/`glob`:

1. **`kanban_notes(action="list", query="...")`** → `get` нужной заметки: что за система,
   какие файлы, какие грабли. `include_body=false`, если нужен только заголовок.
2. **`kanban_code(action="find", query="...")`** → файлы-кандидаты и их символы.
   Дальше `outline` (скелет файла), `symbol` (определение + кто импортирует),
   `explain` (один узел со связями), `path source target` (цепочка импортов),
   `impact`/`related` (что заденет правка).
3. **`read` только названных диапазонов строк** из результата `code`/`notes`.
   Не читать файл целиком «на всякий случай».
4. **`kanban_list_tasks(q="...")`** → `kanban_get_task(task_id)` — **только за историей
   и решениями**: почему выбрано именно такое число, что уже ломалось, какие попытки
   отклонены, какие критерии и коммит. За описанием механики в карточки не ходить.
5. **`kanban_get_task_timeline`** / **`kanban_get_activity`** — что менялось и когда,
   если карточка выглядит противоречиво.
6. **`grep`/`glob`/`search`/`read` без Kanban — только фолбэк**:
   * ресурсы и данные: `src/main/resources/**` (`lang/*.json`, `data/**`, `assets/**`,
     `mixins*.json`, `*.toml`);
   * `build.gradle`, `settings.gradle`, `.bat`, `.gitattributes`, `.gitignore`;
   * логи `run/logs/`, артефакты `tmp/`;
   * внешние исходники `_naruto_sources/` (ваниль 1.20.1 и база 1.8.1) — их в индексе нет;
   * когда индекс устарел или файл не индексируется (см. §3).

Правило простое: **`grep` — это инструмент проверки гипотезы, а не инструмент её поиска.**

**`notes` vs карточки — не путать.** «Как устроена система», «что делает техника X»,
«какие цифры сейчас» — это `notes` (карта) плюс `code` (пути и строки). Карточка задачи
нужна для «почему именно 12 блоков», «что уже пробовали и отклонили», «какие критерии
и коммит». Если заметка уже содержит таблицу и числа — карточки не нужны: это лишние
вызовы и раздувание контекста. Обратный случай: заметка молчит или устарела (сверять
`updated_at` и `code`) — тогда карточка, а не догадка.

### 2. Инструменты (18 штук) и когда какой

| Инструмент | Что делает | Тип |
| --- | --- | --- |
| `kanban_get_project_meta` | доски, колонки и права агента на переходы, категории, счётчики, активные агенты. **Без строк задач** | чтение |
| `kanban_list_tasks` | единый список: `preset` или явные фильтры (`q`, `board`, `column`, `assignee`, `category`, `priorities`), `detail=compact/full`, пагинация `offset/limit` | чтение |
| `kanban_get_task` | карточка: описание, критерии, `stage.allowed_moves`, подзадачи/родители, комментарии, коммиты, `last_review`; `include_context=true` — предпросмотр код-пака | чтение |
| `kanban_get_task_timeline` | комментарии/ревью/события/коммиты инкрементально по `since_id` | чтение |
| `kanban_get_activity` | активность всей доски с отметки времени (что двигали, что закрыли) | чтение |
| `kanban_start_task` | назначить на себя + получить **бриф** и ранжированный код-пак одним вызовом | запись |
| `kanban_finish_task` | критерии + отчёт + файлы + коммит + перенос **одним** вызовом, с валидацией до записи | запись |
| `kanban_create_tasks` | 1–50 задач за вызов на одной доске, сразу с брифом | запись |
| `kanban_update_task` | поля, бриф (`scope_files`, `change_spec`, `verify_cmds`, `out_of_scope`, `budget`), критерии, подзадачи | запись |
| `kanban_move_tasks` | перенос 1–N задач (только соседняя колонка; `state=archived/active/deleted`) | запись |
| `kanban_check_criterion` | закрыть критерий с evidence (обязательно) | запись |
| `kanban_add_task_comment` | отчёт/вопрос в карточку, можно сразу с коммитом | запись |
| `kanban_review_task` | вердикт `verify` или `reject`; нужен лид или явное разрешение владельца | запись |
| `kanban_inbox` | `peek` (не помечает прочитанным), `reply`, `mark_read`, `convert_to_task` — **только личные заметки владельца**, не чаты задач | чтение/запись |
| `kanban_notes` | карта проекта: `list/get/folders/stats/create/update/edit/patch/attach/detach/task/generate/delete` | чтение/запись |
| `kanban_agents` | `list/get/register/use/delete` — идентичность агента | чтение/запись |
| `kanban_code` | индекс кода: `status/diagnose/stats/find/outline/symbol/explain/path/related/impact/preflight/reindex` | чтение |
| `kanban_manage_project` | доски/категории, `create/rename/delete`; удаление — только с согласия владельца | админ |

### 3. `kanban_code` — как искать код без `grep`

Индекс отдаёт **пути, символы и диапазоны строк, но никогда тело файла**. Это дешевле и
точнее grep, потому что не зависит от формулировки и не тащит в контекст лишние строки.

| Действие | Пример | Что вернёт |
| --- | --- | --- |
| `find` | `query="где считается урон от размера и скорость"` | файлы по релевантности + их символы + `why` |
| `outline` | `file=".../CameraSizeMixin.java"` | скелет: классы, методы, строки, импорты, кто импортирует |
| `symbol` | `symbol="CameraSizeMixin"` | определение, пути, `impact` (imports/imported_by) |
| `explain` | `symbol="..."` | один узел с типизированными связями |
| `path` | `source=".../ClientboundSizePacket.java" target=".../PlayerRendererScaleMixin.java"` | кратчайшая цепочка импортов (у нас — 3 шага) |
| `related` | `files=[".../EntitySize.java"]` | входящие/исходящие зависимости |
| `impact` | `task_id=...` или `files=[...]` | что заденет правка (импорты, вызывающие, тесты) |
| `preflight` | `task_id=513`, `budget_tokens=1200` | готовый пакет под бюджет токенов |
| `status`/`diagnose`/`stats` | `detail=true` | свежесть (`git_head`, `built_at`), покрытие, качество (hit@1, recall) |
| `reindex` | — | перестроить индекс после крупных структурных правок |

Ограничения, которые надо помнить:

* индекс покрывает `java` (747), `markdown` (124), `python` (31), немного `js/html`;
  **JSON-ресурсы, `lang`, `data/`, `assets/`, `build.gradle` в него не входят** — для них grep;
* рёбра с `provenance=EXTRACTED` можно считать фактом; `INFERRED`/`AMBIGUOUS` —
  проверять по указанным строкам;
* `status`/`diagnose` показывают `git_head`: если он не равен текущему `HEAD`
  (или `built_at` старый) — `reindex` перед поиском;
* `find` — это ранжирование, а не истина: 1–3 результата смотреть обязательно,
  но окончательный ответ — в коде по диапазонам строк.

### 4. `kanban_notes` — карта проекта

Заметка — это «модульная память»: назначение, таблица классов, инварианты, грабли,
ссылки «куда дальше». Читать её дешевле, чем несколько файлов.

* `list(query=..., module=..., status=..., include_body=false, limit=...)` — поиск по карте;
* `get(note="<id|slug|title|alias>")` — полный текст;
* `task(task_id=513)` — заметки, привязанные к задаче и совпавшие по её файлам
  (`attached` + `suggested`); `start_task` отдаёт то же как `map_notes`;
* `create/update/edit/patch` — записать новый факт: `update(append_body=...)` для
  дописывания, `edit(old_text, new_text)` для точечной правки;
* `attach/detach` — связать заметку с задачей;
* `folders/stats/generate` — структура, счётчики, черновики по индексу;
* `delete` — только с согласия владельца.

Правило гигиены: **узнал что-то переиспользуемое о модуле → допиши в заметку**
(`append_body`, 1–3 строки + ссылка на файл/строку). Детали конкретной задачи — в
комментарий карточки, а не в заметку. Не дублируй `notes/` и `AGENTS.md`.

Внимание на размер: `get` и `task` могут вернуть очень большие тела. Если нужен только
список — `include_body=false`; если карточка — `comments_limit`; если доска —
`detail="compact"`.

### 5. Жизненный цикл задачи и бриф

1. **`get_project_meta`** — узнать доски, колонки и **права на переходы**
   (`agent_can_move_in/out`), чтобы не пытаться двигать туда, куда нельзя.
2. **`list_tasks`** — найти работу: `preset` (`work_queue`, `review_queue`, `stalled`,
   `needs_attention`, `recommended`) или фильтры. Не изобретай свой обход доски.
3. **`start_task(task_id)`** — назначение + бриф + код-пак. Бриф — это **контракт**:
   `scope_files` (что можно менять), `change_spec` (что должно получиться),
   `verify_cmds` (что должно пройти), `out_of_scope` (что нельзя трогать), `budget`.
   Больше 2 файлов вне `scope_files` — стоп и сообщить о блокере, а не «до кучи».
4. Работа: `code`/`notes` для контекста, правки только по брифу.
5. **`finish_task`** — одним вызовом: `criteria_evidence` (индексы 1-based + evidence),
   `summary`, `verification`, `files_changed`, `commit={hash,subject,branch}`,
   `move_to`, `if_unmodified_since=<updated_at из start_task>`. Валидация идёт **до**
   записи: неверный индекс, пустое evidence или запрещённый переход вернут ошибку и
   ничего не сохранят.
6. Ошибки: `VALIDATION_ERROR` — исправить вход; `STALE_TASK_STATE` — перечитать карточку;
   `APPROVAL_REQUIRED` — спросить владельца, **не** повторять с
   `user_explicitly_approved=true` наугад.

Переходы — только в соседнюю колонку. В `review` — только когда все критерии закрыты
(иначе нужно явное разрешение владельца). `review_task` доступен лиду проекта.

### 6. Идентичность агента и роли

`kanban_agents(action="list")` — **первый вызов перед любой записью**. Переиспользуй
существующий `agent_id`, не регистрируй дубль. В проекте сейчас один активный лид
`lead` (Lead Orchestrator) и много исторических worker-записей.

* `register(agent_id=..., name=..., role="lead"|"worker")` — один раз, если такого нет;
  лид в проекте один, takeover — только с согласия владельца;
* `use(agent_id)` или параметр `agent_id` / `?agent=<id>` в URL — иначе инструменты
  вернут `AGENT_NOT_IDENTIFIED`/`AGENT_AMBIGUOUS`.

Роли на доске: **лид/оркестратор** ставит и распределяет задачи, **кодер** выполняет одну
задачу по брифу, **ревьюер** проверяет и выносит вердикт, **researcher** только читает.
Не смешивай: код пишет кодер, вердикт — ревьюер/лид.

### 7. Субагентам — передавать тот же канон

Каждый субагент стартует с чистым контекстом и по умолчанию идёт в `grep`. Поэтому канон
ниже **уже вшит** в ролевые промпты `.opencode/prompts/{orchestrator,coder,reviewer,explore}.md`
— при вызове субагента добавь только роль, `task_id` и `agent_id`. Если роль-промпт не
подхватился (другой harness/сессия), вставь блок дословно в сам промпт.

```text
ПРОЕКТ: narutomod-addon (Minecraft Forge 1.20.1, Java 17).
KANBAN MCP: http://127.0.0.1:34535/mcp?project=narutomod-addon
ПОИСК — ТОЛЬКО ЧЕРЕЗ KANBAN, grep — фолбэк:
1) kanban_notes(list, query=...) → get: что за система и где живёт.
2) kanban_code(find/outline/symbol/explain/path/impact): пути и диапазоны строк.
3) read — только названные диапазоны, не файл целиком.
4) kanban_list_tasks(q=...) → get_task: только история/решения и «что ломалось»;
   описание механики и числа брать из notes, а не из карточек.
5) grep/glob — только resources (lang/data/assets), build.gradle, логи,
   _naruto_sources/ (ваниль и база 1.8.1). Не начинай с grep.
ПЕРЕД РАБОТОЙ: kanban_agents(list) → использовать существующий agent_id.
ВЗЯТЬ ЗАДАЧУ: kanban_start_task(task_id). Бриф = контракт: меняй только scope_files,
не трогай out_of_scope, прогони verify_cmds; >2 файлов вне scope — стоп и блокер.
СДАТЬ: kanban_finish_task(criteria_evidence=..., summary, verification,
files_changed, commit, move_to, if_unmodified_since) — одним вызовом.
ЗНАНИЕ: переиспользуемый факт → kanban_notes(update, append_body); детали задачи →
kanban_add_task_comment. Не двигай стадии, если роль этого не разрешает.
ОТЧЁТ: что сделано, чем проверено (команда + результат), какие файлы, что осталось.
```

Что добавить по роли:

| Роль | Обязанности | Инструменты |
| --- | --- | --- |
| **Оркестратор / лид** | разобрать запрос, найти дубли (`list_tasks q=`), создать 1–3 задачи с полным брифом, назначить кодера, проверить отчёт, вынести `review_task` | `get_project_meta`, `list_tasks` (presets), `get_task`, `create_tasks`, `update_task`, `move_tasks`, `review_task`, `inbox` |
| **Кодер / исполнитель** | взять одну задачу, прочитать бриф и `map_notes`, править только `scope_files`, прогнать проверки, сдать с evidence | `start_task`, `code`, `notes(task)`, `finish_task`, `add_task_comment` |
| **Ревьюер** | прочитать diff и карточку, проверить критерии и `verify_cmds`, посмотреть `impact`/`related`, вынести `verify`/`reject` (файлы не правит) | `get_task`, `code(impact/related)`, `get_task_timeline`, `review_task` |
| **Researcher** | собрать контекст: заметки, карточки, индекс кода, история решений; ничего не менять | `notes`, `code`, `list_tasks`, `get_task`, `get_activity` |

Требования к субагенту в промпте: (1) явно назвать `task_id`; (2) явно назвать
`agent_id`; (3) запретить `grep` до Kanban; (4) запретить менять стадии/чужие задачи;
(5) потребовать отчёт с командами проверки и путями файлов; (6) попросить записать
переиспользуемый факт в `notes`, а не только в чат.

### 8. Гигиена доски и индекса

* Перед `create_tasks` — поиск дубля (`list_tasks q="<ключевые слова>"`). Одна задача =
  одно изменение; связанное оформляй подзадачей, а не второй копией.
* Бриф пиши так, чтобы его понял субагент без чата: `scope_files` с диапазонами строк,
  `change_spec` с именами символов и целевым состоянием, `verify_cmds` с exit 0.
* Комментарий к задаче — это отчёт: симптом → причина → что сделано → как проверено →
  что осталось. Ссылка на коммит — в том же вызове.
* `notes` и `code` — общие для всех сессий: не оставляй «черновик» в заметке, пиши факт.
* `kanban_manage_project` (доски/категории) и `delete` — только по прямой просьбе
  владельца.

### 9. Типовые сценарии — что реально экономит время

| Задача | Порядок вызовов | Что не делать |
| --- | --- | --- |
| «Почему у техники X такое число/КД?» | `list_tasks(q="X")` → `get_task` → `get_task_timeline` → заметка из `journal` | не читать 10 файлов, чтобы «понять историю» |
| «Где ломается камера/размер?» | `notes(query="размер")` → `code(find="camera eye height size")` → `get_task(347/349/513)` → `read` 3 диапазонов | не начинать с grep по `Camera` |
| «Добавить технику/предмет» | заметка «Разработка/Рецепты правок» + скил `add-jutsu`/`add-item` → `code(find="<похожая техника>")` → карточка/бриф | не изобретать порядок шагов заново |
| «Не дубль ли это?» | `list_tasks(q="<3–5 ключевых слов>")`, `notes(query=...)` | не создавать вторую карточку |
| «Что нового на доске?» | `get_activity(since="<ISO>")`, `list_tasks(preset="review_queue")` | не листать 344 карточки |
| «Передать работу субагенту» | `create_tasks`/`update_task` с полным брифом → `start_task(task_id)` в его промпте | не давать «исправь баг» без `scope_files` |
| «Не раздувать контекст» | `detail="compact"`, `include_body=false`, `comments_limit`, `code(preflight, budget_tokens=…)` | не тянуть тела всех заметок и файлов |
| «Владелец что-то написал» | `inbox(peek, unread_only=true)` → `reply`; чат задачи — `add_task_comment`, а не inbox | не читать/не удалять лишнее (`peek` ничего не помечает) |

Частный случай, ради которого всё это: **перед любой правкой сначала находится карточка**
(или создаётся с брифом), и только потом читается код. Тогда субагент не переоткрывает уже
закрытые вопросы и не ломает числа, которые кто-то выбрал осознанно.

## Сборка и запуск

```powershell
# Gradle 8.1.1 не работает на системной Java 25 — только JDK 17
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
.\gradlew.bat build --offline          # полная сборка (компиляция + reobf) без сети
.\gradlew.bat build                    # то же, если понадобилось что-то скачать (с прокси, см. ниже)
.\gradlew.bat compileJava --offline    # быстрая проверка компиляции аддона
.\run-dev-client.bat       # дев-клиент, сам находит JDK 17
.\run-dev-client-online.bat # первый онлайн-запуск: скачать новые dev-зависимости
.\run-dev-server.bat       # дев-сервер
.\build_and_install.bat    # собрать и положить universal-jar в модпак Beyond Depth
.\release.bat              # выложить готовый jar: version.txt + тег + push + GitHub-релиз (без Gradle)
```

* **Gradle запускать только отдельным обычным терминалом, не из shell-инструмента агента.**
  Это правило появилось после того, как такие запуски оставили несколько zombie-демонов. На Windows
  shell-инструмент агента держит хэндл/job на дочерний `java.exe`; Gradle с `daemon=false` всё равно
  форкает одноразовый демон, и после завершения команды (особенно если она ушла в `background`,
  словила таймаут или harness потерял сессию) процесс остаётся «вышедшим, но не прибранным»:
  `HasExited=True`, один поток, а `~/.gradle/caches/journal-1/journal-1.lock` всё ещё занят. После
  этого ни `build`, ни `runClient` не стартуют до перезагрузки, а `taskkill` уже не помогает.
  Поэтому агент готовит правки и **просит владельца запустить сборку в отдельном терминале**
  (`run-dev-client.bat`, `run-dev-server.bat` или `.\gradlew.bat build --offline`). Если владелец
  явно разрешил запуск из агента в конкретной сессии — только foreground, без `background`, без
  параллельных сборок, с большим запасом по таймауту, и дождаться выхода одноразового демона.
* **Режим Gradle не трогать.** Проект собирается ровно командой из блока выше —
  `.\gradlew.bat build --offline` (или `compileJava --offline`) с `JAVA_HOME` на JDK 17.
  `gradle.properties` уже настроен (`org.gradle.daemon=false`, `org.gradle.jvmargs=-Xmx3G`);
  **не** добавлять `--no-daemon`, **не** задавать `GRADLE_OPTS`, **не** подменять Gradle home через
  `-g`, **не** менять `org.gradle.jvmargs`/`org.gradle.daemon` ради «ускорения». Именно такие
  эксперименты оставляют висящие single-use демоны, которые держат `~/.gradle/caches/journal-1`
  и `~/.gradle/caches/*/fileHashes`, после чего и сборка, и дев-клиент не стартуют до перезагрузки.
  Если демон всё же завис: не плодить новые обходные home, а убить процесс `java.exe` с
  `GradleDaemon` в командной строке (Task Manager / `taskkill /F /PID <pid>`), при отказе доступа —
  из PowerShell, запущенного от имени администратора. Проверка, что всё свободно:
  `Get-Process java | Where-Object { $_.Path -like '*jdk-17*' }`.
  Бывает, что демон уже завершился, но Windows держит его объект и файловые блокировки
  (`HasExited=True`, один поток, `journal-1.lock` «используется другим процессом»); такой zombie
  не убивается даже администратором — помогает только перезагрузка. После неё удалить временные
  `%USERPROFILE%\.gradle2`, `.gradle3` и `.gradle4`, если они остались от обходных запусков.
* **`build --offline` работает.** NeoGradle просит динамические версии своих инструментов
  (`net.minecraftforge:ForgeAutoRenamingTool:1.+:all`, `accesstransformers:8.0.+`), и Gradle лез в сеть
  за списком версий даже при полностью скачанном кэше — из-за этого офлайн-`build` падал на
  `mavenDownloader_net.minecraftforge_ForgeAutoRenamingTool_1.+`, а онлайн-сборка висела на таймаутах
  (до 17 минут). Что сделано в `build.gradle`:
  * `configurations.configureEach { resolutionStrategy { cacheDynamicVersionsFor 365, 'days'; eachDependency { ... } } }`
    закрепляет `ForgeAutoRenamingTool:1.0.2` и `accesstransformers:8.0.4` — ровно те версии, что уже лежат
    в `~/.gradle/caches/modules-2` / `~/.gradle/caches/forge_gradle/maven_downloader`;
  * в `repositories` добавлен локальный Maven-репозиторий `NeoGradleToolCache` на
    `~/.gradle/caches/forge_gradle/maven_downloader` с `metadataSources { artifact() }` — NeoGradle на время
    резолва очищает репозитории проекта, и без этого Gradle отвечал «no repositories are defined».
  Если обновится NeoGradle или понадобится новая версия инструмента: один раз собрать с сетью
  (`.\gradlew.bat build -Dhttp...`), посмотреть фактическую версию в `maven_downloader`/`modules-2`
  и поправить пины. Обычный `compileJava --offline` от этих пинов не зависит и работал всегда.
* Скрипты запускают Gradle с `--offline`: зависимости, Minecraft/Forge, ассеты и нативы уже в кэше
  (`~/.gradle`, `build/fg_cache`, `run/`). Ручной `.\gradlew.bat ...` без сети тоже зови с `--offline`.
  После правки зависимостей — один раз `set NARUTO_ONLINE=1`, дальше снова офлайн.
* База подключается компиляционным слоем: если в `libs/` лежит `NarutoMod-1.20-1.8.1-deobf.jar` —
  берётся он (офлайн), иначе `build.gradle` тянет официальный файл через `curse.maven`
  (`sekwah41s-naruto-mod-225298:4684253`). `libs/` в `.gitignore`: чужие jar в репозиторий не попадают.
  **В этом локальном jar вручную дописан манифест** (`MixinConfigs: mixins.narutomod.json`) и пустой
  `mixins.narutomod.refmap.json`: у деобф-пересборки манифест оказался пустым, из-за чего миксины базы
  (`client.LocalPlayerMixin`, `client.PlayerModelMixin`, `common.TripWireBlockMixin`) в дев-клиенте
  **вообще не грузились** — поведение базы в тестах отличалось от собранной сборки (так «двойной
  прыжок дважды» и не поймали в деве). Если jar заменят на свежий, повторить и проверить, что в
  `run/logs/latest.log` есть `Registering mixin config: mixins.narutomod.json`:
  `jar ufm libs\NarutoMod-1.20-1.8.1-deobf.jar <manifest.txt>`; бэкап лежит рядом (`*.jar.bak`).
* **Java не читает `HTTP_PROXY` из окружения**, поэтому Gradle без сети важных мавенов падает таймаутом
  (`Connection timed out` на `maven.neoforged.net` / `api.modrinth.com`). Если в системе задан прокси
  (`$env:HTTP_PROXY`, у нас `http://192.168.0.250:2081`), передай его JVM явно:
  `.\gradlew.bat build -Dhttp.proxyHost=192.168.0.250 -Dhttp.proxyPort=2081 -Dhttps.proxyHost=192.168.0.250 -Dhttps.proxyPort=2081`.
  Проверить прокси до сборки: `Invoke-WebRequest -Uri https://maven.neoforged.net/releases/ -Proxy $env:HTTP_PROXY -Method Head`.
* Релизный jar (без суффикса `-SNAPSHOT`) собирается с `$env:IS_RELEASE='true'` — иначе `build.gradle:55`
  добавляет к версии `-SNAPSHOT`. Результат: `build/libs/NarutoModAddon-1.20-<version>-universal.jar`.
  Ловушка: если забыть переменную, сборка проходит успешно, но свежий jar называется `-SNAPSHOT-universal`,
  а релизный файл остаётся **старым** — и копирование `*-universal.jar` в папку модов уносит предыдущую
  сборку. Проверять перед копированием: время файла или `javap -p -cp <jar> <класс>` (что новый код на месте).
* **Выкладка релиза — `release.bat`** (обёртка над `tools/release.ps1`). Берёт **готовый** jar из
  `build\libs` и Gradle не запускает вовсе: синхронизирует `version.txt`, коммитит
  `chore(release): v<версия>`, ставит аннотированный тег, пушит ветку и тег в `origin`, создаёт
  GitHub-релиз с jar и заметками из `git log`. Флаги: `release.bat 1.2.0`, `-DryRun` (только план),
  `-SkipPush` (коммит и тег локально, команды пуша на экран). Сборку релиза в CI не используем:
  workflow из апстрима слушают `master` и требуют секретов. Подробности — `notes/build.md`,
  раздел «Публикация релиза».
* Дев-клиент идёт с JEI 15.71.0.224 (`runtimeOnly`, CDN Modrinth): это только dev-удобство, код мода на
  его API не опирается.
* **Сторонние dev-моды** добавляются одной командой:
  `.\.venv\Scripts\python.exe tools/add_dev_mod.py <modrinth-slug>`. Скрипт берёт Forge 1.20.1-версию,
  рекурсивно добавляет required-зависимости и пишет `runtimeOnly fg.deobf(...)` в маркированный блок
  `build.gradle`; после этого один раз нужен онлайн-запуск `.\run-dev-client-online.bat` (сам берёт
  прокси из `HTTP_PROXY`/`HTTPS_PROXY`) для скачивания jar в кэш, дальше всё снова офлайн.
  Если мод падает на старте с `No refMap loaded` (в jar нет refmap для миксинов), его deobf-jar
  патчится `tools/patch_dev_jar.py` в `libs/` и подключается условным `runtimeOnly fg.deobf(files(...))`.
  Подробности — skill `add-dev-mod`. В релизный jar такие моды не попадают.
* **Curios в дев-клиенте — только патченый jar.** Релизный Curios реобфусцирован (SRG-имена
  `f_35978_`, `m_36063_`), а дев-игра работает на official-именах; `fg.deobf` для локального файла
  его не переименовывает, и refmap закрывает только методы, но не `@Shadow`-поля. Отсюда
  `@Shadow field f_35978_ was not located` на бутстрапе и `NoSuchFieldError: f_256982_` в обычном
  коде. `tools/patch_curios_dev.py` берёт готовую таблицу SRG→official (MCP
  `srg_to_official_1.20.1.tsrg` из кеша Gradle или `build/createSrgToMcp/output.srg`) и переписывает
  соответствующие UTF-8 константы во всех классах, после чего убирает `refmap` из `curios.mixins.json`
  и пишет `libs/curios-forge-5.14.1+1.20.1-dev.jar`; `build.gradle` подключает его как dev-only
  `runtimeOnly`, если файл есть. Обновили Curios в модпаке — пересоздать:
  `.\.venv\Scripts\python.exe tools\patch_curios_dev.py <пак/curios.jar> libs/curios-forge-5.14.1+1.20.1-dev.jar`.
  Наш код от Curios не зависит (рефлексия), без файла слоты просто не тестируются в деве.
* **Слоты Curios нужно не только объявить, но и выдать сущности.** У Curios 5.14.1 в jar лежат
  только определения слотов (`data/curios/curios/slots/*`), но нет `entities/player.json` — без
  назначения у игрока **ноль слотов**, и кнопка открывает пустую панель. Поэтому аддон держит
  `data/narutoaddon/curios/entities/player.json` со списком `necklace`, `charm`, `belt` и
  `chakra_seal` (так же поступают Artifacts/ElytraSlot своими `curios/entities/*.json`). В модпаке
  Artifacts добавляет свои слоты, файлы просто сливаются.
* **Тесты в игре делает пользователь.** Агент доводит код до `build`/`compileJava` и останавливается;
  клиент, сервер и игровые сценарии не запускает. Автотест готовить только по отдельной просьбе:
  `runClient --args=--quickPlaySingleplayer=clonetest`, `runServer --args=--nogui`, проверка по маркеру
  `say <МАРКЕР>` в логе, артефакты — в `tmp/`/`run/` (системный temp не засорять).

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

## Исходники Minecraft и Forge (вне репозитория)

Декомпилированные исходники ровно нашей сборки лежат **рядом с проектом**, чтобы не засорять корень:
`E:\DefaultDF\Programming\Qwen\Projects\_naruto_sources\mc_sources_1.20.1-forge-47.1.62\`
(Forge 1.20.1-47.1.62, моджанг-имена, ~5500 `.java`): `Player.java`, `LivingEntity.java`,
`PlayerRenderer.java`, `EntityDimensions.java`, `Attributes.java` и т.д. **Читать ванилу и Forge
только оттуда** через `Grep`/`Read` по `net/minecraft/...`, не `javap` и не байт-код. Если папки нет —
её можно пересоздать (см. ниже) или декомпилировать нужный jar заново.

Получено Vineflower из
`%USERPROFILE%\.gradle\caches\forge_gradle\minecraft_user_repo\net\neoforged\forge\1.20.1-47.1.62_mapped_official_1.20.1\forge-1.20.1-47.1.62_mapped_official_1.20.1.jar`
(декомпилятор — `org.vineflower:vineflower:1.12.0` из кэша модулей). Пересоздать:

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$vf="$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\org.vineflower\vineflower\1.12.0\85570609a0a5941a7d2918b6260b209de810f66f\vineflower-1.12.0.jar"
$mc="$env:USERPROFILE\.gradle\caches\forge_gradle\minecraft_user_repo\net\neoforged\forge\1.20.1-47.1.62_mapped_official_1.20.1\forge-1.20.1-47.1.62_mapped_official_1.20.1.jar"
& "$env:JAVA_HOME\bin\java.exe" -Xmx4G -jar $vf -dgs=1 -hdc=0 $mc "E:\DefaultDF\Programming\Qwen\Projects\_naruto_sources\mc_sources_1.20.1-forge-47.1.62"
```

**Не брать** `sourcesAndCompiledWithNeoForge_*.jar` из `~/.gradle/caches/neoformruntime/` — там
исходники другой версии (1.21), и их API вводит в заблуждение (например, `Attributes.SCALE` есть в
1.21, но **нет** в 1.20.1). В сборку папка не входит (`sourceSets` — только `src/main/java`).

### Исходники базового мода: `_naruto_sources\base_sources_narutomod-1.8.1\`

Рядом, в той же внешней папке, лежат **настоящие исходники базы** из
`libs/NarutoMod-1.20-1.8.1-sources.jar` (111 `.java` + ресурсы). Вопросы про поведение базы (ключевой
обработчик, `NinjaData`, пакеты, `COMBO_MAP`, тогглы) решать чтением
`...\base_sources_narutomod-1.8.1\com\sekwah\narutomod\...`, а не `javap` по `*-deobf.jar`.

### Внешние справочники для 1.20.1 (без декомпиляции)

* **Javadoc ванилы и Forge 1.20.1** — https://lexxie.dev/forge/1.20.1/ (есть и `net/minecraft/...`,
  например `.../net/minecraft/world/entity/player/Player.html`). Быстрый ответ «какой метод/событие
  есть в этой версии».
* **Браузер моджанг-маппингов** — https://mappings.dev/1.20.1/ и https://linkie.shedaniel.dev/ :
  обфусцированное имя ↔ `official`/`mojmap`/`srg`, сравнение версий.
* **Документация Forge 1.20.1** — https://docs.minecraftforge.net/en/1.20.1/ (datagen:
  `/en/1.20.1/datagen/`). Смотреть именно ветку `1.20.1`, а не `1.21.x`.
* **Mixin** — https://github.com/SpongePowered/Mixin/wiki . Если инжект «не сработал», включить
  `-Dmixin.debug.export=true` (или `@Debug(export = true)` на миксине) и посмотреть готовый класс в
  `run/.mixin.out/class/` — видно, попал ли инжект и куда.
* **Ресурсы ванилы** (текстуры, модели, `lang`, звуки) — https://mcasset.cloud/1.20.1/
* **Генераторы JSON** (измерения, worldgen, лут, датапак) — https://misode.github.io/dimension/ ,
  https://misode.github.io/worldgen/
* **Parchment** (имена параметров вместо `p_36166_` + javadoc, опционально) —
  https://parchmentmc.org/docs/getting-started.html ; артефакт
  `org.parchmentmc.data:parchment-1.20.1:2023.09.03@zip`. Подключается в `build.gradle` слоем к
  `mappings channel: 'official', version: '1.20.1'`; требует одной онлайн-сборки. Если подключить —
  декомпилировать исходники из parchment- jar, тогда они читаются с нормальными именами.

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
| `.opencode/skills/error-cookbook/scripts/cookbook_tool.py` | `search`/`index`/`validate` для `notes/cookbook/`. |

Уже существующие утилиты в `tools/` (`jutsu_index.py --layout`, `combo_audit.py`,
`skilltree_preview.py`) используются вместе с этими отчётами, а не вместо них.

Правило: при системной ошибке Forge/Mixin/синка/ассетов сначала ищи рецепт через `error-cookbook`;
если найден новый паттерн — обобщи и допиши соответствующую главу, а не создавай файл под частный
баг. `verify_all.py` должен вернуть 0 до сдачи задачи.

## Хрупкие места (подробности — в `notes/pitfalls.md`)

* `player.pick(...)` видит только блоки. Цель — `util/Targeting#lookedAtEntity`, блок — `#lookedAtBlock`.
* `Player` переопределяет `getDimensions(Pose)` и `getStandingEyeHeight(...)` **без `super`**, а
  `PlayerRenderer` — `scale(AbstractClientPlayer, ...)` без `super`. Миксин на `Entity#getDimensions` или
  `LivingEntityRenderer#scale` для игрока не сработает вообще: размер нужно вешать на переопределения
  (`mixin/common/PlayerDimensionsMixin`, `mixin/client/PlayerRendererScaleMixin`). Атрибута `SCALE` в
  1.20.1 нет — он появился в 1.20.2.
* Смена измерения пересоздаёт клиентское тело: масштаб надо отправлять заново
  (`SizeEvents#onChangedDimension`) и пересчитывать хитбокс на `ClientPlayerNetworkEvent.Clone`, иначе
  камера и хитбокс откатываются к обычному росту.
* `Player#tick` сбрасывает `noPhysics` каждый тик: флаги движения ставить в `LivingTickEvent`, на обеих
  сторонах (Камуи-фаза, сцепление).
* **`noPhysics` не даёт вида спектатора.** Ванильный рендер не читает этот флаг нигде, кроме блочного
  оверлея: «прозрачность» спектатора — это отдельные проверки `isSpectator()` в `LevelRenderer`
  (culling), `FogRenderer`, `ScreenEffectRenderer` и `LivingEntityRenderer`. Поэтому у фазового тела
  Камуи свои миксины (`Phasing*`) и своя рассылка состояния (`PhasingBroadcast`), а не один флаг
  движения; подробности — в `notes/pitfalls.md`.
* **Стойки живут в двух наборах.** Тоггл, включённый из меню, попадает в набор аддона
  (`AddonNinjaData.getToggleAbilityData()`), включённый клавишами — в набор базовой капабилити
  (`base.getToggleAbilityData()`), и тикают их разные циклы. Проверять «включено ли» только
  `abilities/ToggleState.isActive(ninjaData, id)`; `getToggleAbilityData()...contains(...)` видит лишь
  свой набор и молча врёт для стойки, включённой другим путём.
* `GoalSelector` не сортирует по номеру: при равных приоритетах отобрать флаг нельзя, «всегда работающий»
  гол должен иметь номер меньше всех (подбор лута — 0).
* У базы есть свои миксины (`client/LocalPlayerMixin`, `client/PlayerModelMixin`, `common/TripWireBlockMixin`):
  свой аналог без отключения базового даёт двойной эффект — так «двойной прыжок» срабатывал дважды
  (`mixin/common/BaseDoubleJumpDisarmMixin` глушит базовый триггер).
* Access transformer не доезжает до compile-classpath: приватные поля открывать mixin-аксессором, не
  рефлексией по Mojang-имени.
* Аддон **переиспользует** контент базы через алиасы (`NarutoItems.X = com.sekwah.narutomod.item.NarutoItems.X`).
  Такой предмет/блок/снаряд — экземпляр **базового** класса, а не нашей копии, поэтому `instanceof <наш класс>`
  для него всегда `false`. Бонусы брони из-за этого не начислялись, имя под маской не скрывалось. Проверять
  оба класса (или держать таблицу «предмет → поведение»).
* `LivingSpawnEvent.CheckSpawn` в 1.20.1 нет — `MobSpawnEvent.PositionCheck`.
* Свой `ChunkGenerator`: реализовать **все** абстрактные методы, включая `addDebugScreenInfo`;
  `applyBiomeDecoration` — no-op, иначе биомные фичи дорисуют «потолок». Параметр — `WorldGenLevel`.
* `Level#getHeight` на клиенте для незагруженного чанка отдаёт `minY` — подменять синканной высотой.
* `ItemStack` пишет count байтом: копии предметов клампить по 127, а сундук хранит количества отдельно.
* Ванильная регенерация от еды (до 2 HP/с) сильнее любого слива HP — гасить `LivingHealEvent`, если
  техника «сжигает» жизнь.
* `Component.keybind` зависит от раскладки — буквы комбо считать из кода клавиши (`JutsuScreen#keyLetter`).
* Forge зовёт `onExplosionDetonate` до урона и отдаёт тот же список — фильтр союзников делать там.
* `.gitattributes` (LF для `version.txt`, CRLF для `*.bat`) не откатывать: иначе ломается сборка jar.
* `Entity#lerpTo` у обычной сущности — это `setPos` без интерполяции: позиционные пакеты «шагают»,
  поэтому движение считать от возраста на обеих сторонах (Чибаку).
* `@Sync` и NBT — не одно и то же. `syncGlobally` нужен, если поле должны видеть все (Хенге), иначе его
  получает только владелец капабилити.
* Порядок регистрации голов и `MeleeAttackGoal#stop` (сбрасывает цель) — учитывать при голах, которые
  временно отбирают флаг (подбор лута).
* **В структурах блоки с соединениями сами НЕ соединяются, и флаги тут не помогают.**
  `WorldGenRegion#setBlock` (а структуры пишут именно в него) **игнорирует аргумент flags** — ни с 2,
  ни с 3 соседние формы не пересчитываются. Поэтому забор/стена/панель, поставленные через
  `defaultBlockState()`, рисуются столбиком, даже если рядом стоит другой забор.
  Лечение: задавать соединения **в состоянии блока**. Для заборов есть `world/FenceLine.java`:
  в него объявляют ячейки (`rail`) и столбы (`anchor`), он отдаёт готовый `BlockState` со всеми
  `NORTH/SOUTH/EAST/SOUTH/WEST`, поэтому линия сходится и на границе чанков, где сосед ещё не записан.
  Для окон — `Blocks.GLASS`; `GLASS_PANE`/`IRON_BARS`/`*_WALL` в структурах лучше не использовать.
* **Тег биомов для структуры с несуществующим id молча убивает структуру целиком** (в 1.20.1 нет
  `#minecraft:is_plains`): в `run/logs/latest.log` будет `Couldn't load tag [...]` и `Not all defined tags
  ... are present in data pack`. После правки тегов worldgen — всегда проверять эти строки.
* `terrain_adaptation: beard_thin` во время генерации **срезает** рельеф вокруг постройки до `minY` её
  bounding box, поэтому реальная земля может оказаться на 2–4 блока ниже посчитанного якоря. Наши
  структуры поэтому используют `terrain_adaptation: none` и сами выравнивают площадку (`fillBelow`).
  И осторожно с `fillBelow`: начинать засыпку нужно НИЖЕ собственного пола (`groundY - 3`), иначе первая
  же проверка попадает в блок, который мы только что поставили, и функция выходит.


## Подробности

Справочник разложен по темам в `notes/` (индекс — `notes/README.md`):

| Файл | Темы |
| --- | --- |
| `notes/build.md` | Gradle, JDK 17, офлайн-сборка, дев-клиент/сервер |
| `notes/clones.md` | тени-клоны, ИИ, рабочие смены, рендер |
| `notes/techniques.md` | техники второго набора, предметы, оружие, броня |
| `notes/combos.md` | **актуальные комбо** из `ComboLayout`/`ComboGroup` и механизм ввода |
| `notes/dojutsu.md` | Шаринган, Бьякуган, Риннеган, Дхарма, Тенсейган, Сенриган |
| `notes/friends.md` | друзья и союзники |
| `notes/progression.md` | чакра, стамина, освоение, медитация |
| `notes/skills.md` | дерево скилов |
| `notes/data-sync.md` | NBT-снимок и синхронизация клиента |
| `notes/debug.md` | `/naruto debug`, `/jutsu`, `menuclick` |
| `notes/wiki.md` | устройство `docs/` и правила `notes/WEBChanges.md` |
| `notes/pitfalls.md` | грабли, на которые уже наступали |
| `notes/reuse.md` | что уже есть и как переиспользовать: аура режима, требования к режимам, эффекты, индекс систем |
| `notes/modes/` | каталог режимов, стоек и трансформаций (01–08, метрики) |
| `notes/mode-comparison.md` | сравнение режимов: баланс, DPS, TTK, урон на чакру |
| `notes/journal/` | датированные пакеты правок и история решений |

`AGENT_NOTES.md` оставлен как короткая заглушка со ссылкой на `notes/README.md`; новый текст туда не
добавлять.

## Границы проекта (важно)

- Единственный источник для сверки поведения — официальная база Sekwah `NarutoMod-1.20-1.8.1-universal.jar`.
- `NarutoMod-1.20-1.11.0-deobf.jar` — сборка пользовательского форка (StandarterDF), а не официальный релиз;
  наборы классов и ресурсов у 1.8.1 и 1.11.0 не совпадают.
- Поэтому контент 1.11.0 нельзя просто «взять и смешать» с 1.8.1: его нужно переписывать заново.
- Любой контент из 1.11.0 (предметы, блоки, сущности, механики и т.п.) делается в пакете `narutoaddon` и
  сверяется по поведению с базой 1.8.1.
- Не копировать код и ресурсы из `*-deobf.jar` 1.11.0: это чужая сборка, декомпиляция и перенос кода
  нарушают авторские права. Допустимо только изучение поведения как ориентира.
