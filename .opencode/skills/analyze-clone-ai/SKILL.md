---
name: analyze-clone-ai
description: Быстрый разбор логов и поведения ИИ клонов аддона Naruto — как найти конкретного клона по trace ID, построить таймлайн его состояний/техник, отличить зависание от heartbeat, сопоставить событие с кодом голов/CloneCombatAI/WorkerTrace и выявить причину бага. Использовать, когда просят «почему клон не работает», «завис», «не бьёт», «не использует технику», «проанализируй ИИ клонов», «посмотри лог клона», «разбери баг клона», «добавь/проверь логирование клонов».
---

# Analyze Clone AI — быстрый разбор клонов и багов

Цель: за несколько команд понять, **что делал конкретный клон**, **чего он не сделал** и **какая проверка в коде это объясняет**.

Диагностика уже встроена в мод: пиши не догадки, а `trace=`, `t=`, состояния и события из лога.

## 0. Источник истины (что уже есть)

| Что | Где |
| --- | --- |
| Запись трейса | `src/main/java/com/sekwah/narutoaddon/entity/ai/WorkerTrace.java` |
| Стабильный ID клона | `ShadowCloneEntity#getTraceId()`, NBT `TraceId`, 6 hex |
| Лог | логгер `narutoaddon` → `run/logs/latest.log`, префикс `[CloneTrace ...]` |
| Конфиг | `workerDebugLog` (default `true` — лог в файл), `cloneDebugChat` (default `false` — в чат не пишет) |
| Команды | `/naruto debug clonelog on\|off` (алиас `workerlog`), `/naruto debug clones` (алиас `workers`) — **доступны без OP** |
| Анализатор | `tools/clone_log_analyzer.py` |
| Карта поведения | `notes/clones.md`, Kanban-заметки «Клоны-рабочие: профессии и смены», «Головы ИИ: бой и охрана», «Сущности: клоны, рабочие, снаряды» |

Формат строки:

```text
[CloneTrace Combat/DUELIST#124 trace=A1F3C9 owner=Steve] CHAKRA_DASH technique=chakra_dash cost=2.0 travelled=5.20 target=Zombie | t=1020 pos=(12, 64, 20) life=29s hp=1.0 hand=iron_sword[250/250] torches=0 bag=0 chakra=18.0/20.0
[CloneTrace Worker/FARM#125 trace=B2E4D0 owner=Alex] TARGET_FOUND target=(-3, 63, 8) | t=1030 ...
[CloneTrace Meditating#126 trace=C3D5E1 owner=Steve] CHARGING low chakra | t=1080 ...
```

`kind` — `Worker/<job>`, `Combat/<role>` или `Meditating`.
`#124` — текущий entity id (меняется после перезагрузки), `trace=A1F3C9` — постоянный ID для грепа.
`t=` — `level.getGameTime()` в тиках (**20 тиков = 1 секунда**).
`life=` — осталось секунд, `hp=`, `hand=` (прочность в скобках), `bag=`, `torches=`, `chakra=cur/max`.

## 1. Триаж за минуту

### 1.1 Найти клона

В игре: `/naruto debug clones` — покажет `#id trace=... kind=... owner=... state=... detail=... t=... pos=... hp=... chakra=...`.

В логе:

```powershell
# сводка по всем клонам
.\.venv\Scripts\python.exe tools\clone_log_analyzer.py

# конкретный клон по trace
.\.venv\Scripts\python.exe tools\clone_log_analyzer.py --trace A1F3C9

# только последние строки / окно по игровому времени
.\.venv\Scripts\python.exe tools\clone_log_analyzer.py --trace A1F3C9 --since 12000 --until 13000
.\.venv\Scripts\python.exe tools\clone_log_analyzer.py --owner Steve --kind Combat --state CHAKRA_DASH

# машинный вывод для точных подсчётов
.\.venv\Scripts\python.exe tools\clone_log_analyzer.py --trace A1F3C9 --json

# если нужно грепнуть сырой лог
Select-String -Path run\logs\latest.log -Pattern 'trace=A1F3C9'
```

Анализатор сам:
* считает состояния/техники/ошибки (`WARN` = `WorkerTrace.fail` или `WARN`-строка);
* показывает первый/последний `t`, длительность, последнее состояние;
* скрывает одинаковые heartbeat-повторы в таймлайне (показать: `--heartbeats`);
* поддерживает `.log.gz`, `--owner`, `--kind`, `--state`, `--contains`, `--last`, `--json`.

### 1.2 Что проверить в первую очередь

1. Есть ли `SPAWN` (или хотя бы другие события)? Нет событий вообще → проверь `workerDebugLog`, путь лога и что клон вообще серверный.
2. Какой `kind/role/job` и `owner`? У боевого — `Combat/DUELIST|VANGUARD|SKIRMISHER|CHIBI|HUNTER`, у рабочего — `Worker/FARM|MINE|CHOP|HUNT|FISH` (+ guard).
3. Что меняется между событиями? Повтор **одного и того же** `state` + `detail` — это heartbeat (раз в 100 тиков = 5 с), а не прогресс.
4. Есть ли `fail`/`WARN` (`NO_TOOL`, `PATH_BLOCKED`, `TUNNEL_STALLED`, `SPOT_UNREACHABLE`, `ABANDONED`, `DEFEATED`)?
5. Хватает ли ресурсов: `hp`, `chakra=cur/max`, `hand=empty`/прочность, `life=0s`.
6. Сравни `t` событий: 20 тиков = 1 с. Разрыв в 10–20 тиков — нормальный throttle, разрыв в сотни тиков без событий = простой/застревание.

## 2. Где искать причину в коде

Поиск — по канону: `kanban_notes` → `kanban_code`/`kanban_notes(get)` → `read` только нужных строк. `grep` — для логов, `lang`, `data`, `notes`, `_naruto_sources/`.

| Симптом / событие | Куда смотреть |
| --- | --- |
| Не появился `SPAWN` | `ShadowCloneJutsuAbility` (основной призыв), а также `ShadowShurikenEvents`, `IllusoryDoubleAbility`, `LimboAbility`, `StorageChestAbility` — у них свой путь создания, `SPAWN` может отсутствовать, но `POP`/события будут |
| Клон сразу исчез | `POP` (`lifeLeftTicks`, `DEALT`/`DEFEATED`), `ShadowCloneEntity#pop/die`, `CloneExtendedArts.onClonePop` |
| Стоит/не идёт | `WorkerBlockGoal`, `CloneFollowOwnerGoal`, `CloneCombatAI.meleeApproachPoint`, `WorkerMineGoal` (`PATH_BLOCKED`), `WorkerFishGoal` (`SPOT_UNREACHABLE`) |
| Не начинает смену | `WorkerBlockGoal#canUse/canContinueToUse`, `hasRequiredTool`, `WorkerMineGoal`, `WorkerFishGoal`, `WorkerHuntGoal`; `WorkerGuardGoal` |
| Боевой не атакует | `CloneMeleeAttackGoal#canUse`, `CloneCombatAI.wantsRangedCombat/shouldThrowKunai/wantsShieldUp/wantsBladeGuard`, `CloneRangedAttackGoal`, `CloneKunaiGoal`, приоритеты голов в `ShadowCloneEntity#registerGoals` |
| Атакует не ту цель / союзников | `ShadowCloneEntity#setTarget` (`Friends`, worker self-defence), `CloneDefendOwnerGoal`, `CloneOwnerHurt*Goal`, `CloneHuntHostileGoal` |
| Нет техники (dash/eye/art) | `AbilityUnlocks.isUnlocked`, `CloneModes.dataOf(clone)` (глаз/режим кастера), `ToggleState.isActive`, `CloneSelfArts.canSpend`, `useCloneChakra`, cooldown-теги в `getPersistentData()` |
| Спамит техникой | считай события по `t`: `CHAKRA_DASH`, `KUNAI_THROW`, `RANGED_SHOT`, `THEMATIC_*`, `SIX_PATHS_*`; сверь с `DASH_COOLDOWN`, `KUNAI_COOLDOWN_*`, `SQUAD_KUNAI_COOLDOWN`, `PAIRED_COOLDOWN`, `RAM_COOLDOWN` |
| Умирает слишком быстро | `DEFEATED source=...`, последние `hp=`, `SHIELD_UP`/`SHIELD_RAM`/`BLADE_GUARD`/`PALM_BLOCK`/`ROTATION`, `CloneModes.mitigateBlow` |
| Рабочий не несёт добычу | `WorkerBlockGoal` (`collect`, `depositInSupplyChest`), `WorkerFishGoal#CATCH`, `bag=`, `ClonePickupLootGoal`, `WorkerJob` |
| Слишком много логов | `HEARTBEAT_TICKS=100`, `MIN_STATE_INTERVAL=10` в `WorkerTrace`; новые `event` не должны зваться каждый тик |

### 2.1 Быстрые сигнатуры багов

* `NO_TOOL` + `hand=empty` или маленькая прочность → `hasRequiredTool()` / `WorkerBlockGoal`, `WorkerFishGoal`, `WorkerHuntGoal`.
* `NO_WORK`, `NO_WATER`, `LOOKING_FOR_WATER` повторяется → пустой поиск/радиус/`workerHome`; смотреть `WorkerBlockGoal#find`, `WorkerFishGoal#findSpot`.
* `PATH_BLOCKED`, `TUNNEL_STALLED`, `SPOT_UNREACHABLE`, `ABANDONED`, `PLAN_DROPPED` → путь, защищённый блок, `abandoned`-таймер, `clearPath`/`nextStand`.
* `WAIT_CHAKRA` → `WorkerTechniques` не смог списать чакру; сверить `chakra=cur/max` и `canSpend`.
* `DEFENDING` повторяется / смена не продолжается → цель не сброшена (`setTarget`, `HurtByTargetGoal`) или `WorkerBlockGoal#isDefending()`.
* Combat: много `MELEE target=...`, но нет `MELEE_ATTACK` → дистанция/`canAttack`/`attackCooldown`/цель вне досягаемости; проверить `CloneMeleeAttackGoal#tick`, `meleeReach`.
* Нет `CHAKRA_DASH` → нет узла `chakra_dash`, дистанция не 4–12, нет земли/линии, резерв 20 %, `DASH_READY_TAG` не истёк, клон `SKIRMISHER`/`CHIBI` и удар не готов.
* Нет `KAMUI_PHASE_STEP` → не активна `KamuiPhaseAbility`, кулдаун `KAMUI_PHASE_TAG`, дистанция вне 4–12, резерв чакры, нет `onGround`.
* Нет `KUNAI_THROW` → нет куная/лука в руке, не та дистанция роли, нет LOS, `KUNAI_READY_TAG`/`KUNAI_LAST_THROWN_TAG`/`KUNAI_VOLLEY_READY_TAG` ещё тикают, клон `isRushOnly`/`isWorker`/`isMeditating`.
* Нет `RANGED_SHOT` → `wantsToShoot()`, нет стрел, `CloneCombatAI.isShotLineClear` вернул false (союзник на линии), не хватило заряда `requiredChargeTicks`, или закончился боезапас.
* Нет `GENTLE_FIST_WAVE` при Бьякугане → `JukenEvents.isCloneGentleFist` требует пустую руку + открытый Бьякуган + стойку/узел, а также стамину и чакру клона.
* Нет `SHIELD_UP` / `BLADE_GUARD` → нет щита/меча, `wantsShieldUp`/`wantsBladeGuard` вернул false (натягивание лука, `isRushOnly`, медитация, рядом нет цели/недавнего удара).
* `GATE_SHOCKWAVE` без смерти/без 8 врат → `CloneModes.onCloneDeath` вызывается только на смерти и при `getGateCount() >= MAX_GATES`; не путать с обычным `DEFEATED`.
* `SPAWN`/`POP`/`DEFEATED` без `trace=` → строка старого формата до обновления; проверь, что сервер запущен на новой сборке.

## 3. Как добавить недостающий лог (если события нет)

Логируй **только в момент успешного действия** (после оплаты/проверок/эффекта), на серверной стороне:

```java
// одноразовое событие/техника
WorkerTrace.event(clone, "NEW_TECHNIQUE",
        "technique=some_id cost=" + cost + " target=" + target.getName().getString());

// для длящегося состояния — стабильный detail, иначе спам на каждый тик
WorkerTrace.state(clone, "MELEE",
        "target=" + target.getName().getString() + " role=" + role.name());

// проблема, которую надо видеть как WARN
WorkerTrace.fail(clone, "NO_TOOL", "fishing rod is missing or broken");
```

Правила:
* не дублируй `trace`, `owner`, `t`, `pos`, `hp` — их уже добавляет `WorkerTrace.emit`;
* в `detail` давай `technique=<id>`, `cost=`, `target=`, `mode=`, чтобы анализатор и `--contains` искали по ключам;
* `state` не должен включать меняющееся каждый тик число (дистанцию, обратный отсчёт), иначе throttle не поможет;
* не логируй на клиенте и не пиши в чат напрямую — чат отключается `cloneDebugChat`;
* если добавил новые состояния техник/рабочих — коротко отрази их в `notes/clones.md` и проверь `verify_all.py`.

## 4. Сценарий «разбери баг клона» (готовый порядок)

1. Получи `trace` (из игры `/naruto debug clones` или из сводки анализатора).
2. Просмотри окно вокруг проблемы:
   ```powershell
   .\.venv\Scripts\python.exe tools\clone_log_analyzer.py --trace A1F3C9 --since 12000 --until 12600 --json
   ```
3. Выстрой хронологию: `SPAWN` → первое состояние → первая техника → fail/смена цели → `POP`/`DEFEATED`. Сверь `t` (20 тиков = 1 с).
4. Найди по строке состояния место в коде (`WorkerTrace.event(... "STATE"` / `WorkerTrace.state(... "STATE"` через `kanban_code`/`grep` по строке), прочитай проверки до этого места.
5. Сверь ожидаемое поведение с заметками (`notes/clones.md`, Kanban-карты голов и рабочих), а не с догадкой.
6. Сформулируй причину как «событие X не появилось, потому что условие Y в файле Z:строка ложно при значениях из лога (chakra=..., hand=..., role=..., t=...)».
7. Если правишь логирование — добавь событие в точку успеха, проверь на коротком окне, что нет спама, прогони:
   ```powershell
   .\.venv\Scripts\python.exe .opencode/skills/verify-naruto-change/scripts/verify_all.py
   ```
8. Gradle-сборку агент не запускает: попроси владельца выполнить `.\gradlew.bat build --offline` с JDK 17.

## 5. Формат ответа по багу

```text
Клон: trace=A1F3C9 (Combat/DUELIST, owner=Steve, entity #124)
Окно: t=12000..12600 (30 c), найдено событий: N, WARN: M
Что было: SPAWN -> MELEE -> ... -> DEFEATED source=...
Чего не было / что странно: нет CHAKRA_DASH, хотя дистанция 6 блоков...
Причина: <условие в коде + ссылка file:line + значения из лога>
Проверка/фикс: <что изменено или что проверить в игре; чем проверено>
```
