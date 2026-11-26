---
name: add-dev-mod
description: Добавить сторонний мод (Modrinth, Forge 1.20.1) только в dev-сборку аддона Naruto — без компиляции против него и без попадания в релизный jar. Использовать, когда просят «добавь мод X в дев-сборку», «поставь Target Dummy для тестов», «нужен мод для проверки урона/клонов» и т.п.
---

# Добавление мода в dev-сборку

Цель: мод загружается в `run-client`/`run-server` (и в тестовую сборку), но **не** попадает в
компиляцию аддона и **не** уезжает в `*-universal.jar`.

## Быстрый путь (Modrinth)

Всё, что нужно, — одна команда из корня проекта:

```powershell
.\.venv\Scripts\python.exe tools\add_dev_mod.py <slug-или-ссылка>
```

Примеры:

```powershell
.\.venv\Scripts\python.exe tools\add_dev_mod.py mmmmmmmmmmmm
.\.venv\Scripts\python.exe tools\add_dev_mod.py https://modrinth.com/mod/mmmmmmmmmmmm
.\.venv\Scripts\python.exe tools\add_dev_mod.py moonlight --version 1.20-2.16.39-forge
.\.venv\Scripts\python.exe tools\add_dev_mod.py jei --dry-run
```

Что скрипт делает сам:

1. Находит проект на Modrinth по slug/ссылке.
2. Берёт **последнюю release-версию для Forge 1.20.1** (или `--version`, если версия нужна
   конкретная).
3. Рекурсивно добавляет **required-зависимости** (например, Target Dummy тянет Moonlight Lib).
4. Пишет строки `runtimeOnly fg.deobf("maven.modrinth:<slug>:<version>")` в размеченный блок
   `build.gradle`:
   ```
   // --- dev mods: managed by tools/add_dev_mod.py ---
   ...
   // --- end dev mods ---
   ```
5. Повторный запуск с тем же модом ничего не дублирует.

Проверить без правки файла: добавить `--dry-run`.

## После добавления — один онлайн-запуск

Gradle работает офлайн, и новых jar в кэше ещё нет. Поэтому **один раз**, из отдельного терминала:

```powershell
.\run-dev-client-online.bat
```

Это тот же запуск, что `run-dev-client.bat`, но без `--offline`: он скачивает новые зависимости в
кэш и сразу открывает дев-клиент. Скрипт сам находит JDK 17 и сам передаёт Gradle прокси из
`HTTP_PROXY`/`HTTPS_PROXY` (Java эти переменные не читает, поэтому без `-D...` онлайн-резолв висит
на таймаутах). Дополнительные аргументы Gradle можно дописать как обычно:
`.\run-dev-client-online.bat --stacktrace`.

Дальше снова обычные офлайн-запуски `.\run-dev-client.bat` / `.\run-dev-server.bat`.
Агент Gradle сам не запускает — по правилам проекта сборку запускает владелец.

## Проверка

- В `run/logs/latest.log` при старте: мод в списке загруженных, без `Missing dependency` и
  `NoSuchMethodError`.
- В дев-клиенте мод виден в креативе/настройках; для Target Dummy — предмет `dummmmmmy:target_dummy`.
- Если мод не появился: проверить, что версия именно **Forge 1.20.1** (не NeoForge-only) и что
  required-зависимость попала в блок.

## Если мода нет на Modrinth

1. Положить jar в `libs/` (папка в `.gitignore`, чужие jar в репозиторий не коммитятся).
2. Добавить в тот же блок условную строку:
   ```groovy
   def someDevJar = file('libs/SomeMod-1.20.1.jar')
   if (someDevJar.exists()) {
       runtimeOnly fg.deobf(files(someDevJar))
   }
   ```
3. Если это **реобфусцированный релизный** jar, а код мода использует SRG-имена (`f_12345_`,
   `m_67890_`) и миксины с `@Shadow`, `fg.deobf` для локального файла его не переименует — в дев-игре
   будет `NoSuchFieldError`. Тогда нужен dev-вариант/patch как у Curios:
   `tools/patch_curios_dev.py` (см. AGENTS.md, раздел про Curios).

## Если мод падает на миксине: `No refMap loaded`

Симптом в логе старта:

```
Critical injection failure: @WrapOperation ... could not find any targets matching
'm_6475_(...)V' in net.minecraft.world.entity.LivingEntity. No refMap loaded.
```

Это мод, у которого в jar **нет refmap** для миксинов: в проде игра сама на SRG-именах, поэтому
ему refmap не нужен, а в dev-игре имена official, и Mixin не может перевести цель. Лечится тем же
приёмом, что Curios, но универсальным скриптом:

1. Взять **deobf**-jar, который уже сделал ForgeGradle (не релизный из `modules-2`):
   `~\\.gradle\\caches\\forge_gradle\\deobf_dependencies\\maven\\modrinth\\<slug>\\<version>_mapped_official_1.20.1\\*.jar`
   (он появляется после первого онлайн-запуска).
2. Пропатчить:
   ```powershell
   .\.venv\Scripts\python.exe tools\patch_dev_jar.py `
     "$env:USERPROFILE\.gradle\caches\forge_gradle\deobf_dependencies\maven\modrinth\<slug>\<version>_mapped_official_1.20.1\<name>.jar" `
     libs\<name>-dev.jar
   ```
3. В `build.gradle` заменить maven-строку мода на условную локальную (maven-строку оставить
   закомментированной, чтобы `add_dev_mod.py` не добавил непропатченный jar снова):
   ```groovy
   // runtimeOnly fg.deobf("maven.modrinth:<slug>:<version>")
   def devJar = file('libs/<name>-dev.jar')
   if (devJar.exists()) {
       runtimeOnly fg.deobf(files(devJar))
   }
   ```
4. После обновления мода — повторить патч (старый `libs/*-dev.jar` удалить).

## Чего не делать

- Не добавлять dev-мод через `implementation` — иначе исходники начнут компилироваться против него,
  и без мода сборка сломается.
- Не класть dev-моды в `src/main/resources` и не подключать их к `jar`/`reobf` — релизный jar не
  должен содержать чужие моды.
- Не менять режим Gradle (`--no-daemon`, `GRADLE_OPTS`, `-g`) ради загрузки новой зависимости.
