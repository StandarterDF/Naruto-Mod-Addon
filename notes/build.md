# Сборка и запуск

> Часть разбитого справочника (бывший `AGENT_NOTES.md`). Индекс — `notes/README.md`.

```powershell
# ВАЖНО: Gradle 8.1.1 не работает на системной Java 25 — только JDK 17
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'; .\gradlew.bat build      # или compileJava
.\run-dev-client.bat      # дев-клиент (сам находит JDK 17)
.\run-dev-server.bat      # дев-сервер (сам находит JDK 17)
```

**Скрипты запускают Gradle с `--offline`, интернет для дев-сборки не нужен.** Все зависимости,
Minecraft/Forge, ассеты и нативы уже лежат в кэше (`~/.gradle`, `build/fg_cache`, `run/`), а версии
плагинов и зависимостей в `build.gradle` зафиксированы точными числами (никаких `1.+` / `[1.0,2)`),
поэтому Gradle не ходит в сеть даже за списками версий. Если менял зависимости и нужно их скачать —
один раз запусти с `NARUTO_ONLINE=1` (`set NARUTO_ONLINE=1`), дальше снова можно без сети. Ручные
команды `.\gradlew.bat ...` без интернета тоже надо звать с `--offline` (иначе Gradle проверяет
репозитории и падает по таймауту, хотя всё уже скачано).

Дев-клиент запускается вместе с **JEI** (Just Enough Items 15.71.0.224) — рецепты можно смотреть прямо в
игре. Зависимость объявлена как `runtimeOnly fg.deobf("maven.modrinth:jei:15.71.0.224")`, репозиторий —
`https://api.modrinth.com/maven`. (Тот же jar лежит и на `maven.blamejared.com`, но с этой машины он
качается по ~300 байт/с, поэтому берём CDN Modrinth — не переключать обратно.) `runtimeOnly` выбран
осознанно: JEI остаётся **только dev-удобством**, он не попадает ни в compile-classpath, ни в публикуемые
jar-ы, и код мода на его API не опирается. Дев-серверу он тоже не мешает: мод сам проверяет сторону
(`DistExecutor.safeRunWhenOn(Dist.CLIENT, ...)`), на выделенном сервере грузится только его common-часть.

**Шейдеры в дев-клиенте** (`maven.modrinth:oculus:1.20.1-1.8.0` + `embeddium:0.3.31+mc1.20.1` +
`euphoria-patches:1.10.5-r5.9.3-forge`) стоят только в dev-блоке `build.gradle`, в релизный jar не
попадают. Сами паки — это ресурсы, а не моды: в `run/shaderpacks/` лежат `ComplementaryUnbound_r5.9.3.zip`
и уже пропатченный `ComplementaryUnbound_r5.9.3 + EuphoriaPatches_1.10.5` (+ его `.txt` настроек).
`run/` в `.gitignore`, поэтому на чистом клоне папку надо скопировать из сборки Beyond Depth
(`versions\Beyond Depth Ver13.0.0\shaderpacks`) или заново пропатчить Euphoria Patcher. Версии специально
совпадают с модпаком — так шейдерный баг воспроизводится в дев-клиенте один в один. После правки блока
нужен **один** онлайн-запуск (`run-dev-client-online.bat`), дальше снова офлайн.

**Тесты в игре делает пользователь, а не агент.** Агент доводит код до успешной компиляции
(`build` / `compileJava`) и на этом останавливается; дев-клиент/дев-сервер и SelfTest-сценарии агент
не запускает. В Minecraft автотесты работают ужасно: долгий запуск, ложные результаты, а игровой
клиент отбирает управление и время. Проверка поведения в игре — всегда за пользователем.

Если пользователь **отдельно** попросит подготовить автотест, приёмы такие (иначе не запускать):

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
.\gradlew.bat runClient --args=--quickPlaySingleplayer=clonetest   # клиент сразу в тест-мир
.\gradlew.bat runServer --args=--nogui                             # нужен run/eula.txt
```

## Публикация релиза

`release.bat` (обёртка над `tools/release.ps1`) — единственная точка выкладки. Он берёт **готовый**
jar из `build\libs`, синхронизирует `version.txt`, делает коммит, ставит тег `v<версия>`, пушит
ветку и тег в `origin` и создаёт GitHub-релиз с прикреплённым jar и заметками из `git log`.
**Gradle скрипт не запускает** — сборки в нём нет вообще, поэтому ему не нужен JDK, офлайн-кэш
и он не оставляет демонов. Сборка делается заранее (`build_and_install.bat` или
`$env:IS_RELEASE='true'; .\gradlew.bat build --offline`), а дальше выкладка занимает секунды.

```bat
release.bat                     :: версия из version.txt
release.bat 1.2.0               :: явная версия
release.bat 1.2.0 -DryRun       :: показать весь план, ничего не менять
release.bat 1.2.0 -SkipPush     :: коммит и тег локально, команды пуша на экран
```

Порядок шагов внутри:

1. **Jar.** Требует ровно `build\libs\NarutoModAddon-1.20-<версия>-universal.jar` и **отказывается**
   выкладывать что-то другое: снапшот-сборка (`-SNAPSHOT-universal`) или jar старше любой другой
   universal-сборки в папке — это признак забытого `IS_RELEASE='true'`, и публикация унесла бы
   старый код под новым номером. Сообщение об ошибке содержит готовую команду пересборки.
   Дополнительно предупреждает, если jar старше последнего коммита.
2. **Проверки до любых изменений.** Есть ли `.git`, не detached HEAD, нет ли незакоммиченных
   изменений в отслеживаемых файлах (иначе тег указывал бы на коммит без этих правок), не занят ли
   тег `v<версия>` другим коммитом, есть ли `origin`, и (без `-SkipPush`) авторизован ли `gh` и не
   существует ли уже такой релиз. Падение на этом шаге ничего не меняет.
3. **`version.txt`** переписывается на выбранную версию и коммитится как `chore(release): v<версия>`.
   Это важно: `build.gradle` берёт версию именно из файла, иначе следующая сборка получит старый
   номер. Если содержимое не изменилось, коммита нет.
4. **Тег** `v<версия>` — аннотированный, на текущий HEAD.
5. **Заметки** — `tmp/release-notes.md`: заголовок, список коммитов от прошлого тега (или последние
   40, если тегов ещё нет), имя jar и SHA-256.
6. **Пуш** ветки, затем тега, затем `gh release create <тег> <jar> --title <тег>
   --notes-file tmp/release-notes.md --verify-tag`.

Восстановление после сбоя: тег и коммит пушатся **до** создания релиза, поэтому при ошибке `gh`
(сеть, лимиты, права) ничего не теряется — скрипт печатает готовую команду `gh release create ...`
для повторного запуска. Если тег уже стоит на HEAD, повторный запуск его переиспользует; если
релиз уже существует, скрипт останавливается, чтобы не перезаписать его — удалять надо осознанно
(`gh release delete <тег> --yes --cleanup-tag`).

Почему не CI: лежащие в `.github/workflows/` `release-please.yml` и `manual-release.yml` пришли из
апстрима, слушают ветку `master` (у нас `main`) и требуют секреты `PAT`/`MODRINTH_TOKEN`/`CURSE_API`.
Для GitHub-релиза они не нужны: `gh` уже авторизован локально, а jar собран и проверен в игре
именно тот, который публикуется — без второй сборки на раннере и расхождений с ней.

Тест-датапаки (в `.gitignore`, создаются заново по мере надобности):

* `run/saves/clonetest/datapacks/clonetest/` — клиентский мир, `minecraft:load` → `clonetest:client_load`.
* `run/world/datapacks/clonetest/` — серверный мир, `minecraft:load` → `clonetest:load`.

Приёмы, проверенные на практике:

* Функции датапака выполняются в точке спавна мира (`~`), поэтому сущностей всегда суммонить
  относительно `~`, а не в `0 0` (в незагруженном чанке они просто не появятся).
* Результат теста проверять по `say <МАРКЕР>` в логе и грепать маркер, а не глазами.
* После теста убивать свой клиент/сервер по PID, у которого в командной строке есть
  `Sekwah_Naruto_Mod`. Чужие java-процессы (например, другой мод в соседнем проекте) не трогать.
* Все тестовые артефакты — только внутри проекта (`tmp/`, `run/`), системный temp не засорять.

## Дополнения по сборке (перенесено из AGENTS.md 2026-12-20)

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

## Исходники Minecraft, Forge и базы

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
