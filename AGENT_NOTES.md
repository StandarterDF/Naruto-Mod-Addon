# AGENT_NOTES.md — подробный справочник мода

Расширенный справочник к `AGENTS.md`: числа, механики, история решений и грабли. `AGENTS.md` — карта
проекта («где что»), этот файл — «как именно это работает». Читать по нужному разделу, целиком не грузить.

Разделы: [Что это](#что-это) · [Сборка и запуск](#сборка-и-запуск) ·
[Тени-клоны](#тени-клоны-главная-фича-порта) · [Техники вне клонов](#техники-вне-клонов) ·
[Второй набор](#техники-и-предметы-второго-набора) · [Додзюцу](#додзюцу-глаза) ·
[Друзья](#друзья-friends) · [Додзюцу 2.0](#бьякуган-20-дхарма-и-тенсейган) · [Чакра и стамина](#восстановление-чакры-и-стамины) ·
[Освоение](#освоение-техник-mastery) · [Дерево скилов](#дерево-скилов-skills) ·
[Отладка](#отладочные-команды-naruto-debug) · [Вики](#вики-docs--не-зона-агента) ·
[Грабли](#грабли-на-которые-уже-наступали)

## Что это

Порт мода **Sekwah's Naruto Mod** на **1.20.1 / Forge 47.1.62** (ветка `master`, версия `1.8.1-SNAPSHOT`).
Корень репозитория — корень проекта. Ремуты: `origin` = форк `StandarterDF/Naruto-Mod` (туда пушим),
`upstream` = оригинал `sekwah41/Naruto-Mod` (обновления: `git fetch upstream && git merge upstream/master`).
Оригинал 1.7.10 лежит в ветке `upstream/release-forge-1-7-10`, её стоит читать при портировании любой
механики: цель — паритет поведения с 1.7.10.

Стиль кода: Java 17, javadoc/комментарии **на английском**, сообщения игроку — через `lang/*.json`
(`en_us.json`, `ru_ru.json`), никаких хардкодных строк.

## Сборка и запуск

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

## Тени-клоны (главная фича порта)

| Что | Где |
| --- | --- |
| Сущность клона | `entity/ShadowCloneEntity.java` |
| Четыре техники | `abilities/jutsus/ShadowCloneJutsuAbility.java` (один класс + `Settings`; медитация — `ChakraMeditationJutsuAbility`) |
| ИИ | `entity/ai/CloneFollowOwnerGoal`, `CloneDefendOwnerGoal`, `CloneOwnerHurtByTargetGoal`, `CloneOwnerHurtTargetGoal`, `CloneRangedAttackGoal`, `CloneUseShieldGoal`, `ClonePickupLootGoal` |
| Рендер | `client/renderer/entity/ShadowCloneRenderer.java` (`MeditatingCloneModel` + `ModelLayers.PLAYER(_SLIM)`) |
| Регистрация/атрибуты | `entity/NarutoEntities.java` |
| Звук | `sounds/NarutoSounds.java` + `assets/narutomod/sounds.json` (`clone_poof.ogg`) |

### Техники

| Техника | Комбо | Чакра | Клонов | Жизнь | Урон | Скорость | КД |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Теневой клон | `C B B V` | 40 | 1 → 4 (по освоению) | 25 с | 2 | 0.3 | 3 с |
| Чиби-клон | `C B V V` | 20 | 1 → 5 (по освоению) | 15 с | 1 | 0.35 | 2 с |
| Мульти-клон | `C B B V B C` | 80 | 4 → 10 (по освоению) | 25 с | 2 | 0.3 | 10 с |
| Медитация (чакра / сенин) | тап `C` / `C B C` | 0 | 2 | **300 с** (до 600 с) | 0 | 0 | 60 с |

**Расход печати.** Печать (`narutomod:chakra_seal`) тратят только **мульти-клон и медитация**
(`Settings#requiresSeal`; обычный и чиби-клон бесплатны), и тратится **одна** печать за каст —
независимо от числа клонов. Проверка в `ShadowCloneJutsuAbility#handleCost`, списание в
`#performServer`; на полном освоении техники печать не нужна вовсе (`Mastery.sealFree`). Креатив
ничего не тратит и может кастовать без печати. Нет печати — `jutsu.fail.noseal`. **Рабочий призыв
(шифт) печати не требует вообще** — см. раздел про рабочих ниже.

### Поведение (паритет с 1.7.10)

* **1 HP у боевого клона**: любой непокрытый удар «попает» его. Урон/скорость/время жизни задаются
  техникой через `applyVariantAttributes` (у одного типа сущности один `AttributeSupplier`, поэтому
  значения ставятся после создания). Исключение — **рабочий**: у него `WORKER_HEALTH = 4` (ставится в
  `setWorker(true)`, там же клон долечивается, если был целым), чтобы он мог пережить удар и ответить.
  В `readAdditionalSaveData` флаг рабочего применяется **до** `super.readAdditionalSaveData`: ваниль
  клампит сохранённое здоровье по максимуму, и без этого раненый рабочий возвращался бы с 1 HP.
* **Щит-«тело» от режимов кастера** (`util/CloneModes#guardMax`): 1 HP клона — это его потолок, поэтому
  стойки кастера превращаются в запас, который удар должен съесть **до** единственного хита. Запас
  пересчитывается раз в секунду (`GUARD_INTERVAL`, доливается `GUARD_REGEN_SHARE = 25 %` от максимума за
  такт), живёт в `persistentData` (`GUARD_TAG`) и снимается в `events/ShadowCloneEvents#onCloneHurt`
  **до** применения урона; удар самого кастера исключён (так клона развеивают). Числа растут с освоением
  стойки и идут по лестнице режимов: Шесть путей 26→52, совершенный плащ 22→40, хвостатый 15→28,
  разделённый 8→16, плащ чакры 6→12, молния 5→10, Сусано — `0.75 × shieldMax` (до 120, стойка чисто
  защитная). Берутся **две сильнейшие** стойки: полный максимум плюс `SECOND_STANCE_SHARE = 40 %` от
  второй, остальное игнорируется — связка «плащ + плащ» делает клона крепче, но не превращает его в
  стену. До этой правки числа были плоскими и стояли не по рангу (Шесть путей 20 против 120 у Сусано),
  из-за чего клон под самым сильным режимом лопался от одного удара.
  **Сага, печати и мелкие защитные стойки были пропущены** — таблица знала только режимы тела из
  `ModeBus`, а Сага вообще не тоггл, а флаг (`INinjaData#isSageMode`). Теперь в таблице есть Сага
  10→18, печать 1 4→8, печать 2 8→16 (обе надеты одновременно — работает то же правило «максимум +
  40 %»), броня Внешнего пути 6 (плоская, как и её +6 брони) и воля Оцуцуки 10 (половина от её
  +20 HP). Проверка при добавлении новой стойки: если она поднимает выживаемость кастера, у неё должна
  быть строка в `guardMax`, иначе клон под ней воюет с одним несчастным HP.
* **Падение клонов**: `ShadowCloneEntity#causeFallDamage` гасит урон, пока `fallDistance <=`
  `SAFE_FALL_DISTANCE = 10` блоков (клон — чакра-конструкт с «подготовкой» кастера, а не мешок с
  мясом, и от лёгкого падения не должен разваливаться). Выше 10 блоков гашение НЕ работает —
  `super.causeFallDamage` наносит обычный урон, и клон с 1 HP (или рабочий с 4) попает на земле.
  Слайм/сено и прочие `Block#fallOn` со своим множителем проходят как обычно.
* Смерть = `dispel()`/`pop()`: облако дыма + `clone_poof`, без лута и без трупа (`dropChance = 0`).
* `pop()` **всегда** отдаёт мешок рабочего **сразу** — и когда истёк срок (`dispel()`), и когда убили
  (`die` → `pop()`). Отложенной выдачи по таймеру больше нет: она выглядела так, будто собранное
  пропало. Убитый клон дополнительно взрывается, если был сделан из бумажной бомбы.
* Клон **не** деспавнится по расстоянию (`removeWhenFarAway = false`), персистентность
  переприменяется в `readAdditionalSaveData` — ванильный `Mob#readAdditionalSaveData` её сбрасывает.
* Цели **без самопоиска врагов**, но защита владельца упреждающая: `HurtByTarget` (клона ударили) →
  `CloneDefendSelfGoal` (**моб взял в цель самого клона**, но ещё не ударил) → `CloneDefendOwnerGoal`
  (**моб уже взял владельца в цель**) → `CloneOwnerHurtByTargetGoal` (владельца ранили) →
  `CloneOwnerHurtTargetGoal` (владелец ударил). Сам клон врагов **не** ищет (`NearestAttackableTargetGoal`
  убран осознанно): иначе он уходит бить пиглинов, с которыми кастер мирно торгует.
* **Мобы выбирают клонов сами** (`mixin/common/NearestAttackableTargetGoalMixin`). Ванильные голы
  целятся ровно в `Player` (`getNearestPlayer` / `getEntitiesOfClass`), а клон — отдельный
  `PathfinderMob`, поэтому без этого миксина моб нападал на клона только после удара (`HurtByTarget`).
  Инжект в `NearestAttackableTargetGoal#findTarget` (RETURN): если игрок не найден, тот же поиск
  повторяется по `ShadowCloneEntity` с **родными** `targetConditions` гола — сохраняются радиус,
  прямая видимость, невидимость и селектор моба (зомбифицированный пиглин поэтому идёт на клона только
  в ярости, пчела — только когда злится, белый медведь — только при детёныше). Голы с типом цели шире
  игрока (`LivingEntity`, `Villager`, `IronGolem`) не трогаются. Если рядом игрок и клон, побеждает
  игрок: поиск клонов идёт только после пустого поиска игрока. Выключатель — `mobsTargetClones`
  в секции `[player.clones]` серверного конфига (по умолчанию `true`). Мобы с собственным поиском
  (`EnderMan`, `Phantom`, `Piglin`) миксин не покрывает — они клонов по-прежнему не видят.
  **`@Shadow` не работает на унаследованные члены** (`"@Shadow method getFollowDistance ... was not
  located in the target class"` при APPLY), поэтому `mob` и `getFollowDistance()` из базового
  `TargetGoal` открыты отдельным миксином `TargetGoalAccessMixin` + интерфейсом
  `util/TargetGoalAccess`, а не шэдоуются в миксине на `NearestAttackableTargetGoal`. Интерфейс
  обязан лежать **вне** `com.sekwah.narutoaddon.mixin.*`: Mixin не даёт трансформируемому классу
  ссылаться на свой пакет (`IllegalClassLoadError: ... is in a defined mixin package ...`).
* `CloneDefendSelfGoal` считается по `Mob#getTarget() == клон`, кулдаун 10–20 тиков, радиус 24 блока,
  только по прямой видимости; медитирующий клон из гола выключен. Цель уходит через `setTarget`, где
  рабочему проходит только самозащита — рабочий клон сюда тоже попадает, но реально берёт цель лишь
  когда его уже ударили, и `WorkerBlockGoal` уступает (`isDefending()`).
* `CloneDefendOwnerGoal` считается по `Mob#getTarget() == владелец`, поэтому ловит именно
  того, кто сам напал на кастера (зомби, скелет, крипер), и не реагирует на корову, которую кастер задел.
  Раз в 10–20 тиков (свой кулдаун) клон сканирует `Mob.class` в кубе 16 блоков вокруг владельца и берёт
  ближайшего; дальше бой ведут обычные `MeleeAttackGoal`/`CloneRangedAttackGoal`, а сам гол сразу
  отпускает цель (`canContinueToUse → false`) и потому не держит флаг. Кандидат обязан быть **в прямой
  видимости** (`LivingEntity#hasLineOfSight`): моб за стеной или в запечатанной пещере, который
  держит кастера в цели, но дойти до него не может, клону не отдаётся — иначе он стоял бы у стены и
  махал кулаками. Медитирующий клон из гола
  выключен, рабочий — тоже: цель уходит через `setTarget`, где рабочему проходит только самозащита.
  В target-селекторе клонов теперь 1 `HurtByTarget` → 2 `CloneDefendSelfGoal` →
  2 `CloneDefendOwnerGoal` → 3 `CloneOwnerHurtByTargetGoal` → 4 `CloneOwnerHurtTargetGoal`.
* У **рабочих** нет целей по чужому выбору: `ShadowCloneEntity#setTarget` при `isWorker()` пропускает
  всё, кроме **самозащиты** — принять можно только того, кто ударил самого рабочего
  (`target == getLastHurtByMob()`), и `null` (сброс цели) проходит всегда. Так рабочий не отвлекается
  на драку по цели владельца (иначе клон с мечом в руке убегал убивать соседских коров, которых задел
  кастер) и не срывается на чужую тревогу (`HurtByTargetGoal#alertOthers` зовёт `setTarget` у соседних
  клонов), но не стоит беспомощно под зомби. Когда цель есть, `WorkerBlockGoal#canUse/canContinueToUse`
  уступают (`isDefending()`), и бой ведёт обычный `MeleeAttackGoal`; цель снимается ванильным
  `HurtByTargetGoal`, после чего смена продолжается. Если рядом лежит лут, рабочий сперва сходит за ним
  (гол лута выше боя) и только потом отвечает обидчику.
* Голы: **подбор лута 0** → бой (дальний бой 1, ближний бой 2) → щит 3 → следование за владельцем 4 →
  двери/прогулка/взгляд. Бой раньше следования — как в 1.7.10: клон с целью идёт в бой, а не липнет
  к кастеру. Лут выше всего (см. ниже): клон сходит за предметом, даже если дерётся или работает.
  `CloneFollowOwnerGoal#canContinueToUse` каждый тик **перечитывает владельца** (`clone.getOwner()`):
  кэшированный `Player` после смерти/респавна кастера указывал на старое тело, и клон шёл к месту
  смерти вместо нового игрока (а при выходе кастера из измерения — вообще в никуда). Мёртвый,
  наблюдатель и игрок из другого измерения фоллоу просто отпускают.
* `isAlliedTo` намеренно не вызывает `super` (иначе любой моб того же типа стал бы союзником) и влияет
  только на выбор цели: кастер может спокойно попать своего клона.
* **Распустить клона ударом.** Удар кастера по своему клону гарантированно его распускает:
  `events/ShadowCloneEvents#onAttackOwnClone` (на `AttackEntityEvent`, `HIGHEST`, только сервер) ловит
  клик и зовёт `dispel()`, а удар отменяет. Ловить это на уроне нельзя: клон копирует офхенд кастера
  (`COPIED_SLOTS`), `CloneUseShieldGoal` держит скопированный щит поднятым всё время боя, а
  заблокированный удар урона не наносит вообще — клон с 1 HP не лопался, и кастер видел «неубиваемого»
  клона. Вдобавок `ShadowCloneEntity#isDamageSourceBlocked` теперь всегда `false` для удара кастера
  (`isCasterBlow`: `getEntity()`/`getDirectEntity()` — владелец), чтобы щит не съедал и остальные его
  попадания. Слабость/нулевой урон (`Player#attack` не зовёт `hurt` при `f <= 0`) тоже больше не мешают.
  Событие приходит и на клиенте — без проверки `isClientSide` был бы двойной дым и звук.
* Имя над головой скрыто (`shouldShowName → false`), иначе клон выдаёт себя биркой.
* Чиби-клон — `scale 0.5` и уменьшенный хитбокс (`CHIBI_DIMENSIONS`).
* **Медитирующий клон** (флаг `Settings#meditating()`, синг `DATA_MEDITATING`): руки пустые, снаряжение и
  эффекты **не** копируются, урон и скорость = 0 (атрибуты `applyVariantAttributes`), а
  `CloneFollowOwnerGoal` / `CloneRangedAttackGoal` / `CloneUseShieldGoal` от него сами отказываются —
  стоит где поставили. Садится через `MeditatingCloneModel` (ноги крестом) + сдвиг вниз в
  `ShadowCloneRenderer#setupRotations`. Баф кастеру выдаёт не клон, а
  `ChakraMeditationJutsuAbility#tickAura` (вызывается из `PlayerEvents#onEntityUpdate`): пока рядом
  (8 блоков) есть медитирующий клон владельца — `+0.2` чакры за тик на каждого и лишний тик в
  `INinjaData#getCooldownEvents()`, то есть КД техник идут вдвое быстрее. **В Режиме Мудреца** тот же
  приток идёт в чакру, как и всегда: сенин-ману в открытом режиме не пополняет никто
  (`NinjaData#addSeninMana` отбрасывает положительный приток), поэтому клоны под режимом полезны
  чакрой и ускорением КД, а не продлением режима. Второй тик снимается копией
  ключей карты, иначе `ConcurrentModificationException`.
* **Доп. чакра медитации**: каждый медитирующий клон в радиусе поднимает **максимум** чакры кастера
  на `CAPACITY_PER_CLONE = 50` через `INinjaData#setChakraCapacityBonus` (у `getMaxChakra()` бонус
  прибавляется к настраиваемому максимуму, сам бонус пишется в NBT (CHAKRA_BONUS_TAG, входит в снимок serializeSyncNBT) и переживает перезаход; `@Sync` на поле не работает). Клон исчез /  отошёл — бонус сбрасывается в том же тике (`tickAura` выставляет его всегда, даже когда клонов нет).
* **Как призывается медитация.** Отдельного комбо `3322` больше нет: техника «расформирована» в
  **тап `C`** (`ChakraChargeAbility`) для чакра-пары и в **удержание `C B C`**
  (`SenjutsuChargingAbility`) для сенин-пары. `C` удержанием — прямое восстановление чакры, `C B C` —
  прямой сбор сенина (и на первом тике он же поднимает пару), тап `C` — `ChakraMeditationJutsuAbility`
  через `ChakraChargeAbility#handleCost(-1)/performServer(-1)`, тап `C B C` — та же медитация через
  `SenjutsuChargingAbility#performServer(-1)`. Освоение, КД, печать и радиус остались у
  `chakra_meditation` (`defaultCombo()` теперь 0, из `ComboLayout` строка убрана — четырёхзначные
  комбо `validate` не проверяет, так что ошибок в лог нет). Гейт — `AbilityUnlocks` по-прежнему по
  узлу `ability:chakra_meditation`: выучил один раз — открылись обе пары.
  * **Пара отличается видом** (`MeditationData.Kind`), а не отдельной техникой: `CHAKRA` кормит
    чакру, `SENIN` тянет природную энергию. Вид стоит на самом клоне (`ShadowCloneEntity#setSeninMeditating`,
    synced `DATA_SENIN_MEDITATION`, NBT `SeninMeditating`), поэтому переживает перезаход и
    восстанавливается из `MeditationData` при следующем тике.
  * **Прокачка пар идёт от родительских техник:** чакра-пара кредитует `chakra_charge` (техника
    восстановления), сенин-пара — `senjutsu_charging`. Обе дополнительно кредитуют саму
    `chakra_meditation`, иначе её радиус и КД перестали бы расти; в меню это не видно, потому что
    строка медитации не показывается.
  * **Пара не тратит чакру.** `CHAKRA_MEDITATION_SETTINGS.chakraCost` снижен до 0: техника — это
    батарея и зарядка, и брать 60 чакры за право поднять зарядку было тупиком (с пустой шкалой каст
    просто отказывал). Цена печати осталась, пока медитация не освоена.
  * **Тап распознаётся и как MIN_ACTIVATE, и как короткий STOP.** Базовый обработчик клавиш на
    быстром нажатии шлёт `MIN_ACTIVATE` (`performServer(-1)`), но на чуть более длинном — обычный
    STOP с `ticksActive` 0..4. `ChakraChargeAbility#performServer` принимает оба (`TAP_TICKS = 4`);
    всё, что дольше, — настоящее удержание и просто качает чакру.
  * **Пара всегда полноразмерная.** Проверка нестабильности (`mastery < 0.1` → шиби/бунт) для
    медитации отключена: `unstable && !settings.meditating()`. Иначе на низком освоении вместо
    двух нормальных клонов выходил шиби или один из них кидался на кастера.
  * **Одна пара за раз, отдых после неё.** `checkCooldown` смотрит не только таймер, но и живые
    линки (`MeditationData`): пока хоть один клон сидит, новая пара не поднимется
    (`jutsu.fail.meditation.busy`). Таймер 60 с (со скидкой освоения и веток) стартует **не при
    призыве**, а когда последний клон пары исчезает (`ShadowCloneEntity#pop` →
    `ChakraMeditationJutsuAbility#onCloneGone`). Иначе КД успевал истечь за время жизни пары, и
    пары стакались по три штуки, а с ними и бонус ёмкости.
  * **Время жизни пары:** 300 с база (`20*300`), ×1.3 от узла `clone_lifetime`, ×(1 + 0.54·mastery)
    от освоения медитации (`ChakraMeditationJutsuAbility#masteryDurationFactor`). Максимум ~600 с
    (10:00); без узла — ~462 с (7:42).
  * **Сенин-пара работает только при неподвижности** (`SenjutsuChargingAbility.isStill`) и не
    кормит открытый Режим Мудреца — иначе саге-режим качался бы стоянием AFK. Её приток идёт через
    `SenjutsuChargingAbility#tickMeditationAura`, а не через чаковый `tickAura`: у каждой пары свой
    цикл, чтобы одна не считала клонов другой.
  * **Меню техник** рисует формы через `Ability.Forms` (`JutsuScreen#appendForms`): золотой ярлык
    «Тап» / «При удержании», имя и описание варианта — тем же стилем, что ветви `ComboGroup`.
    Сенин-вариант для этого носит menu-only id `narutoaddon:senin_meditation` (не регистрируется,
    только имя и описание в lang).
  * **Сенин-пара поднимается только тапом CBC** (21.11.2026). Раньше `SenjutsuChargingAbility`
    звала пару и на первом тике удержания, из-за чего сбор природной энергии неожиданно оставлял
    рядом двух клонов. Теперь `handleChannelling` только собирает, а `performServer` зовёт пару
    при `ticksActive == -1` или коротком STOP (0..4 тика, `TAP_TICKS`), как это делает
    `ChakraChargeAbility`. `summonQuietly`/`canSummonQuietly` у медитации удалены, форма в меню
    переименована на «Тап».
  * **Описания в меню — только для изученного** (21.11.2026). Подсказка строки больше не печатает
    текст запертой техники, её shift/hold-ветвей и форм: у комбо-группы заголовком становится
    изученная ветка (`JutsuScreen#groupDisplay`), а `appendGroupVariant`/`appendForms` пропускают
    невыученное. Раньше строка «Кагуцучи» показывала описание, даже если узел не куплен.

### «Плюшки»: клон наследует стиль боя кастера

Копирование происходит **в момент призыва** (`ShadowCloneEntity(Level, Player, lifetime, chibi)`):
скин владельца, вся экипировка (обе руки + 4 слота брони) и стрелы.

* **Щит** (левая рука владельца → левая рука клона). Мобы в ванили не блокируют, поэтому
  `CloneUseShieldGoal` просто держит щит поднятым (`startUsingItem(OFF_HAND)`), пока у клона есть цель
  и он не стреляет. Дальше работает ваниль: `LivingEntity#hurt` → `isDamageSourceBlocked` → урон 0 и
  износ щита. Для клона с 1 HP это единственный способ пережить удар, поэтому щит поднимается **заранее**,
  а не в ответ на попадание. Цель: поднять щит, когда есть цель; опустить, когда стреляем.
* **Дальний бой** (правая рука владельца → правая рука клона). `CloneRangedAttackGoal` — общий гол для
  лука, арбалета и трезубца (ванильные `RangedBowAttackGoal`/`RangedCrossbowAttackGoal` принимают только
  `Monster`, а клон — `PathfinderMob`): подход, стрейф, интервал 20 тиков, выстрел на дистанции. Отличается
  только зарядка: лук — 20 тиков, арбалет — `CrossbowItem#getChargeDuration` (25 тиков, Quick Charge
  ускоряет), трезубец — 10 тиков. Ближе `MELEE_REACH` (3 блока) клон убирает оружие и работает мечом.
  * **Лук**: выстрел идёт через `ShadowCloneEntity#performRangedAttack` → `ProjectileUtil.getMobArrow`
    (тип стрелы и её эффекты, в т.ч. зельевые/спектральные, сохраняются) + `BowItem#customArrow`
    (зачарования лука: Power, Flame, Punch).
  * **Арбалет**: заряжается сам — `LivingEntity#updateUsingItem` → `CrossbowItem#onUseTick` ставит тег
    `Charged` (проверено, что это работает у мобов: так же заряжаются пиллагеры). Выстрел делает ванильный
    `CrossbowItem#performShooting`, который спрашивает стрелка о снаряде, поэтому
    `ShadowCloneEntity#getProjectile` отдаёт скопированные стрелы (Multishot, Piercing, Quick Charge
    работают как у игрока). Звук `CROSSBOW_SHOOT` клон играет сам: ванильный `releaseUsing` играет его
    только игрокам.
  * **Трезубец**: бросается как у дроуна (`ThrownTrident` + `shoot`). Трезубец — оружие, а не боеприпас,
    поэтому **не расходуется** и бросать его можно сколько угодно. Зачарования снаряда (Impaling,
    Channeling, Loyalty) сохраняются, но вернувшийся по Loyalty трезубец клон не поймает — подхватить
    снаряд на лету умеют только игроки (упавший на землю предмет клон подобрать уже может, см.
    `ClonePickupLootGoal`). Riptide игнорируется (рывок есть только у игрока), бросок выполняется всегда.
* **Стрелы**: тип — из первой стопки стрел в инвентаре владельца, количество — сумма **всех** стрел
  (`ArrowItem`). Это **копия**, инвентарь кастера не тратится. Каждый выстрел из лука или арбалета
  уменьшает запас; когда запас кончился — клон «попает» (`dispel()`), поэтому стрелять вечно он не может.
  Запас живёт в NBT (`Ammo`) и в поле `ShadowCloneEntity#ammo`. Ракеты для арбалета (фейерверки) пока
  не копируются — только стрелы. Копия клампится по `MAX_COPIED_ARROWS = 127`: `ItemStack#save`
  пишет `Count` одним байтом, и кастер с девятью стаками стрел (больше 127) оставлял клону
  отрицательный счётчик, после перезагрузки чанка клон терял колчан и «попал» на первом выстреле.
* **Эффекты кастера** копируются в момент призыва (`copyEffects`): все активные `MobEffectInstance`
  с тем же усилителем и остатком длительности — и баффы, и дебаффы (клона отравленного кастера
  тоже отравит, это честно).
* **Клон из бумажной бомбы** («Explosive Paper» / `narutomod:paper_bomb`). Если кастер в момент
  призыва держит бумажную бомбу в любой руке — клон помечается `explosive` (поле + NBT `Explosive`)
  и **взрывается, когда попает от удара** (`die()` → `explode()`). Голод по чакре и кончившиеся
  стрелы взрыва не дают: они вызывают `dispel()` напрямую, минуя `die()`.
  * Радиус — `NarutoConfig.paperbombExplosionRadius` (тот же, что у самой бомбы); блоки **никогда**
    не ломаются (`Level.ExplosionInteraction.NONE` жёстко), хотя у обычной бумажной бомбы это
    настраивается через `paperbombBlockDamage`.
  * Урон и звук — ванильные, от `Level#explode`. Своим (кастеру и его же клонам) урон и отброс
    не достаются: `events/ExplosionEvents` на `ExplosionEvent.Detonate` выкидывает всех `isAlliedTo`
    из `getAffectedEntities()`. Это работает, потому что Forge вызывает `onExplosionDetonate` **до**
    цикла урона и передаёт тот же самый список (проверено по `patches/.../Explosion.java.patch`).
    Тот же фильтр реализован и для серии взрывов расенсюрикена (там `getDirectSourceEntity()` — сам
    диск, а щадит он сторону владельца диска).
  * Бомба у кастера **не тратится** — это только «метка» стиля клона.
* **Подбор лута**: `entity/ai/ClonePickupLootGoal.java` — подбирает **любой** валяющийся на земле предмет
  (любой `ItemEntity`, без исключений по типу) в радиусе `SEARCH_RANGE` = 8 блоков и отдаёт его тем же
  `collect` → походный сундук, а если владельца нет рядом — в свой мешок. Гол **один на все случаи** и
  стоит на **приоритете 0** — выше боя, следования, щита и рабочих смен. `applies()` отсекает
  клиентскую сторону, медитирующего клона и — главное — **не даёт подбирать, пока кастер не изучил
  технику сундука**: `ShadowCloneEntity#canGatherLoot()` спрашивает у владельца `ability:storage_chest`,
  и без него клон вообще ничего не трогает (иначе он бы сгребал лут в сундук, который кастеру ещё
  нечем открыть). Когда `canGatherLoot()` разрешает, подбирают **все** клоны, включая атакующих: уходя за
  лутом, клон отдаёт боевому голу (`MeleeAttackGoal`) флаг `MOVE`, а его `stop()` ванилью **сбрасывает
  цель** — поэтому цель читается в `canUse()` (`savedTarget`) до старта гола и возвращается в `stop()`,
  если клон не нашёл себе новую. Так он возвращается в драку, а не забывает её.
  Поиск идёт раз в `SEARCH_INTERVAL = 10` тиков, брать можно с `PICKUP_RANGE_SQR` = 4 (два блока — как
  `REACH_SQR` у рабочего). Предмет моложе `SNATCH_TICKS = 10` тиков не трогается (чтобы не хватать
  брошенное в воздухе); ванильный `ItemEntity#hasPickUpDelay()` **не** уважается — иначе брошенный
  кастером предмет клон ждал бы две секунды и выглядело бы, будто он его не видит. Недостижимый предмет
  бросается через `GIVE_UP_TICKS = 120` / `STUCK_TICKS = 40` и забывается на `FORGET_TICKS = 400`,
  иначе клон вечно стоял бы над ним. Дропы с убийства забираются мгновенно, ещё в
  `ShadowCloneEvents#onLivingDrops` (для **любого** клона, включая боевого, и тоже только под
  `canGatherLoot()`; без техники сундука дропы остаются на земле), так что гол добирает только
  то, что осталось лежать.
  **Про приоритеты в ваниле**: `GoalSelector` перебирает голы в порядке регистрации (множество —
  `LinkedHashSet`, сортировки по номеру нет), а `WrappedGoal#canBeReplacedBy` отдаёт флаг только тому,
  у кого номер **строго меньше**: `this.isInterruptable() && other.getPriority() < this.priority`,
  где `isInterruptable()` по умолчанию `true` у любого гола. Отсюда два следствия: при равных
  приоритетах выигрывает зарегистрированный раньше, но **отобрать** флаг у уже работающего гола с равным
  приоритетом нельзя, и гол, который должен работать всегда, обязан иметь номер меньше всех — иначе его
  `canUse()` просто не вызовут. Проверено по байткоду `joined-...-srg.jar`: `Goal.m_6767_()` — это
  `isInterruptable()` (`return true;`), а `MeleeAttackGoal#stop()` зовёт `mob.setTarget(null)`, если
  цель не креативный/наблюдающий игрок.
* **Координация оружие/щит**: единая точка правды — `ShadowCloneEntity#wantsToShoot()` (есть дальнобойное
  оружие, для лука/арбалета есть стрелы, цель дальше `MELEE_REACH`). Дальнобойное оружие берёт верх на
  дистанции, щит — в ближнем бою; оба гола спрашивают этот метод, поэтому они не дерутся за руки клона.
  Если добавляешь третью «плюшку» с использованием рук — добавляй её условие туда же.

Новая «плюшка» обычно = новый `Goal` в `entity/ai/` + регистрация в `registerGoals()` +
(если нужно) копирование предмета в `copyEquipment`/`copyAmmo` + поза рук в `ShadowCloneRenderer`.
Голы регистрируются всегда, а применяются по условию — так клону не нужно пересобирать цели, если предмет
появился или пропал.

### Рендер

`ShadowCloneRenderer` переключает `wideModel`/`slimModel` по скину кастера, берёт скин у загруженного
`AbstractClientPlayer` (иначе `DefaultPlayerSkin` по UUID) и выставляет позы рук как `PlayerRenderer`:
`ArmPose.BLOCK` для щита, `ArmPose.BOW_AND_ARROW` для натянутого лука, `ArmPose.THROW_SPEAR` для
замаха трезубцем, `ArmPose.CROSSBOW_CHARGE`/`CROSSBOW_HOLD` для арбалета, иначе `ITEM`/`EMPTY`.

## Техники вне клонов

### Солдатские пилюли (`narutomod:military_pills`)

`item/MilitaryPillItem.java` — еда (`FoodProperties`), а на `finishUsingItem` (только на сервере):
`+35` чакры и стамины (`INinjaData#addChakra/addStamina`, оба клампят), Speed I + Haste I на 30 с и
Regeneration I на 8 с, плюс `getCooldowns().addCooldown(this, 60*20)` — минута, дольше действия баффов.
Текстура `textures/items/military_pills.png` лежала в моде неиспользованной ещё с 1.7.10 (там предмет
звался `item.military_pills.name=Military Pills`), так что модель — одна ссылка `narutomod:items/military_pills`.
Рецепт — рукописный `data/narutomod/recipes/military_pills.json` (в проекте датагена нет вообще, `data/`
до этого не было): sugar + wheat + glowstone dust → 3 штуки. В креатив-таб «материалы» добавлено.

### Бревно-метка (`narutomod:chakra_marker`)

`abilities/jutsus/ChakraMarkerJutsuAbility.java` — CHANNELED, комбо `C B B V` → **`C B B V C`** (5
печатей; удлинено по просьбе — двух знаков было слишком мало):

* **Тап** (`MIN_ACTIVATE`, `ticksActive == -1`, `canActivateBelowMinCharge()` по умолчанию true) — обмен:
  кастер встаёт туда, где бревно, бревно — туда, где стоял кастер (15 чакры). То есть возврат «домой»
  и возврат «обратно» стоят по техники.
* **Удержание** — поставить новое бревно под ноги (25 чакры), старое стирается.

Логика:

* Бревно — сущность `entity/ChakraMarkerEntity.java` (`Mob`, `MobCategory.MISC`): не двигается
  (`setNoGravity`, `isPushable → false`, голов нет вовсе), не деспавнится
  (`setPersistenceRequired` + переприменение в `readAdditionalSaveData`), светится портальными
  частицами раз в 4 тика, знает своего владельца (`Owner` в NBT). Рендер — тем же
  `SubstitutionLogModel` + `SubstitutionLogRenderer.SUBSTITUTION_LOG`, отдельный `ChakraMarkerRenderer`.
  **Владелец может снести своё бревно ударом** (`hurt`: источник — владелец → `discard`, заодно
  чистятся `markerLoc` и id сущности), а `kill()` теперь `discard` — раньше `/kill` был no-op и
  застрявшее бревно не убиралось ничем.
* **Самоочистка осиротевших брёвен.** При спавне id сущности пишется владельцу в persistent data
  (`ChakraMarkerEntity.ENTITY_TAG`). Раз в 20 тиков `tick` сверяет его, если владелец онлайн:
  id не совпал (старое бревно осталось в незагруженном чанке или это дальняя половина обмена) →
  `discard`. Для старых сохранений без id — сверка по `markerLoc`/измерению (радиус 2,5 блока).
  Владелец оффлайн — бревно не трогается, это его путь назад.
* Координата и измерение бревна живут в `INinjaData#getMarkerLoc/getMarkerDimension/setMarkerLoc`
  (`NinjaData`: поля + `serializeNBT`/`deserializeNBT`, **без** `@Sync`). В отличие от метки подмены
  (только в памяти) бревно переживает выход из игры — это и есть смысл.
* Стирание старого бревна — поиск `getEntitiesOfClass(ChakraMarkerEntity.class, AABB(координата).inflate(2),
  e -> e.isOwnedBy(player))` в его измерении. Если чанк старого бревна не загружен, оно не найдётся —
  теперь это не навсегда: при загрузке чанка бревно с несовпавшим id снесёт самоочистка (см. выше).
* Обмен между измерениями запрещён (`jutsu.fail.wrongdimension`), в одном — на любой дистанции; в
  сообщениях `jutsu.fail.nomarker` / `wrongdimension` (в RU-файле нашлись свои строки для них, но у
  остальных ванильных `jutsu.fail.*` русских переводов как не было, так и нет).
* `getTranslationKey(ninjaData, ticksActive)` добавляет `.mark` при удержании, ровно как у подмены:
  «You cast Chakra Marker» / «... - Log Planted».

### Слышимость печатей

`network/c2s/ServerJutsuCastingPacket` больше не играет звук печати миром: вместо
`Level#playSound(null, x, y, z, ...)` (это слышали **все** в 16 блоках, включая тех, кто ещё не ниндзя)
пакет `ClientboundSoundPacket` рассылается вручную по `ServerLevel#players()` только тем, у кого
`isNinjaModeEnabled()`, радиус — `SEAL_HEARING_RANGE = 16`. Сам кастер в этот список попадает, поэтому
свои печати слышит. `gameEvent(JUTSU_CASTING)` остался без изменений — sculk/варден реагируют на любого
кастера. Громкость (`SoundSource.PLAYERS`, 1.0) та же, так что в настройках звука ничего не поменялось.

## Техники и предметы второго набора

Всё ниже — один батч, добавленный после клонов. Комбо свободны и не конфликтуют с ванильными
(`1`, `2`, `3`, `12`, `121`, `1332`, `1322`):

| Техника / предмет | Комбо | Тип | Расход | Файл |
| --- | --- | --- | --- | --- |
| Кулак чакры | `C C` | TOGGLE | 0.02 чакры/тик + 1 за блок + 3 за удар | `abilities/utility/ChakraFistAbility.java` + `events/ChakraFistEvents.java` |
| Чакра-щит | `B V B` | INSTANT | вся чакра (мин. 20) | `abilities/jutsus/ChakraShieldAbility.java` + `events/ChakraShieldEvents.java` |
| Второе дыхание | `V V B` | INSTANT | вся чакра (мин. 60), КД 10 мин | `abilities/jutsus/SecondBreathAbility.java` + `events/SecondBreathEvents.java` |
| Регенерация чакрой | `V B B C` | TOGGLE | 6 чакры + 1 еда за 2 HP (2 HP/с) | `abilities/jutsus/ChakraRegenerationAbility.java` |
| Рудокоп (Земля) | `C V V C` | INSTANT | 10 чакры + 4 за каждый сломанный блок (нужна кирка в руке) | `abilities/jutsus/OreExcavationJutsuAbility.java` |
| Широкий прокоп (Земля) | `C B B` | TOGGLE | 2 чакры за каждый доп. блок (нужен инструмент в руке) | `abilities/jutsus/WideDigAbility.java` + `events/WideDigEvents.java` |
| Земляная стена (Земля) | `B C V` | CHANNELED | 0.5 чакры/тик, тап — 5, КД 3 с | `abilities/jutsus/EarthWallJutsuAbility.java` + `world/EarthWallSavedData.java` + `events/EarthWallEvents.java` |
| Чутьё руды (Земля) | `C C V` | INSTANT | 30 чакры, КД 30 с | `abilities/jutsus/OreSenseAbility.java` + `network/s2c/ClientboundOreSensePacket.java` + `client/ClientOreSenseData.java` + `client/renderer/OreSenseRenderer.java` |
| Костер (Огонь) | `B C B` | INSTANT | 20 чакры (нужно смотреть на бревно) | `abilities/jutsus/CampfireJutsuAbility.java` |
| Огненное Дыхание (Огонь) | `C V B C` | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/FireBreathJutsuAbility.java` |
| Водяное Дыхание (Вода) | `C V B V` | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/WaterBreathAbility.java` |
| Ветряное Дыхание (Ветер) | `C V B B` | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/WindBreathAbility.java` |
| Дыхание Роста (Дерево) | `C V C C` | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/WoodBreathAbility.java` + `abilities/jutsus/AbstractBreathAbility.java` |
| Расенган | `C B B C B` | CHANNELED | 0.6 чакры/тик | `abilities/jutsus/RasenganJutsuAbility.java` |
| Расенсюрикен | `C B B C B V` | CHANNELED | 1 чакры/тик + 25 за бросок | `abilities/jutsus/RasenshurikenJutsuAbility.java` + `entity/jutsuprojectile/RasenshurikenJutsuEntity.java` |
| Восемь врат | `V B B B` | CHANNELED | 25 чакры + 15 стамины за врата (тап — открыть следующее); удержание последней клавиши — закрыть (врата 1–7, бесплатно) | `abilities/jutsus/EightGatesAbility.java` |
| Камуи | `B V V C C` | CHANNELED | 40 чакры шаг / 1.5 за тик + 30 за затяг | `abilities/jutsus/KamuiJutsuAbility.java` + `events/KamuiEvents.java` |
| Фазовое тело Камуи | `V C B` | TOGGLE | 0.4 чакры/тик | `abilities/jutsus/KamuiPhaseAbility.java` + `events/KamuiEvents.java` |
| Сбор природной энергии | `V B C` | CHANNELED | бесплатно, только стоя и не в Режиме Мудреца; 0.10→0.35/тик по освоению | `abilities/jutsus/SenjutsuChargingAbility.java` |
| Режим Мудреца | `V B V` | INSTANT | 50 сенин-маны на вход, 0.1/тик; лок на вход 3 мин → 30 с (выбило) / 15 с (сам снял) | `abilities/jutsus/SageModeAbility.java` |
| Гендзюцу | `C B C` | INSTANT | 35 чакры, КД 10 с | `abilities/jutsus/GenjutsuJutsuAbility.java` + `events/GenjutsuEvents.java` |
| Чувство чакры | `C B C C` | CHANNELED | удержание — 0.3 чакры/тик; тап — ночное зрение за 1 чакру/с | `abilities/jutsus/ChakraSensingAbility.java` + `network/s2c/ClientboundSensingPacket.java` + `client/ClientSensingData.java` + `client/gui/SensingGUI.java` |
| Возврат клонов | `V C C` | INSTANT | 30 чакры, КД 5 с | `abilities/jutsus/CloneRecallAbility.java` |
| Хенге | `V C V` | INSTANT | 30 чакры, КД 5 с | `abilities/jutsus/HengeJutsuAbility.java` + `client/renderer/HengeRenderEvents.java` |
| Чакра-нить | `B B C` | CHANNELED | 0.25 чакры/тик | `abilities/jutsus/ChakraThreadAbility.java` |
| Сцепление чакрой | `C C B` | CHANNELED | 0.15 чакры/тик | `abilities/jutsus/ChakraAdhesionAbility.java` + `client/ClientAdhesionHandler.java` |
| Адаптация тела | `V B B` | TOGGLE | 0.2 чакры/тик, в лаве 0.5 | `abilities/jutsus/BodyAdaptationAbility.java` |
| Дымовая завеса | `V V V` | INSTANT | 25 чакры, КД 20 с | `abilities/jutsus/SmokeScreenAbility.java` + `entity/SmokeCloudEntity.java` + `events/SmokeScreenEvents.java` |
| Питание чакрой | `C V V` | CHANNELED | удержание копит запас еды из инвентаря; тап включает/выключает плавное питание из запаса | `abilities/jutsus/ChakraFeedingAbility.java` |
| Подавление звука | `B B B` | TOGGLE | 0.2 чакры/тик | `abilities/jutsus/SilenceAbility.java` + `mixin/common/GameEventDispatcherMixin.java` + `events/SilenceEvents.java` |
| Походный сундук | `B V C` | INSTANT | бесплатно | `abilities/jutsus/StorageChestAbility.java` + `menu/SupplyChest*.java` |
| Чакра-печать | — | предмет | 1 за призыв клонов | `NarutoItems.CHAKRA_SEAL` |
| Печать рабочего | присесть + комбо клонов | режим клонов | бесплатной печати нет; 75 чакры за призыв | `entity/WorkerJob.java` + `entity/ai/WorkerBlockGoal.java` |
| Чакра-батарея | — | предмет | хранит 500, привязка к первому владельцу; сама питает поддерживающие техники | `item/ChakraBatteryItem.java` |
| Рамен | — | предмет (еда) | — | `NarutoItems.RAMEN` |
| Самехада / Кубикирибочо | — | оружие | — | `item/ComboSwordItem.java` + `events/ComboSwordEvents.java` |

Ключевые решения:

* **Кулак чакры** — сила живёт в Forge-событиях, а не в способности: `PlayerEvent.BreakSpeed` множит
  скорость копания от `1.2` до `2.5` по освоению (`ChakraFistAbility#breakSpeedMultiplier`; правится
  **на обоих сторонах**, иначе клиент рисует медленное копание),
  `BlockEvent.BreakEvent` берёт по 1 чакре **за сломанный блок** (не за тик), `LivingHurtEvent` —
  3 чакры за ближний удар и `+3` урона. `handleCost` дополнительно держит регенерацию чакры
  «придавленной» (`REGEN_DELAY = 10`, обновляется каждый тик) — стойка стоит не только 0.02/тик.
  Способность реализует `Ability.Toggled`, состояние спрашивается через
  `ChakraFistAbility.isActive(ninjaData)` (`getToggleAbilityData().getAbilitiesHashSet().contains(ID)`).
  **`event.getNewSpeed()` — это уже посчитанная ванилью скорость вместе с множителем инструмента**
  (`ForgeEventFactory.getBreakSpeed` вызывается в конце `Player#getDigSpeed`, после
  `inventory.getDestroySpeed(state)`, Efficiency и Haste), так что `* 2.5` масштабирует «скорость с
  киркой», а не добавляет фиксированные «в два раза». `originalSpeed` для этого не годится — он бы
  выбросил чужие бонусы.
  **Освоение — по работе, а не по времени:** удержание даёт `IDLE_MASTERY_CREDIT_PER_TICK` =
  `1/(30·60·20)` (один каст за **полчаса** простоя — почти ноль), а основной вклад идёт из событий:
  `MASTERY_CREDIT_PER_BLOCK` = `1/32` каста за блок (`onBlockBroken`, до проверки чакры — скорость уже
  отработала, даже если стойка в этот момент досуха) и `MASTERY_CREDIT_PER_HIT` = `1/8` каста за удар
  (`onLivingHurt`, только если чакра на удар нашлась и `+3` реально применились). Кредит считается
  через `Mastery.recordCredit(...)`, потому что `recordMasteryCredit` в `Ability` — `protected` и из
  `events/` недоступен.
* **Чакра-щит** — «вторая полоска здоровья», показанная как броня. Вся чакра превращается в пул
  очков (`INinjaData#getShieldPoints`), пул висит на атрибуте `Attributes.ARMOR` как
  `addTransientModifier` с фиксированным UUID (`ChakraShieldAbility.applyShield/removeShield`), а урон
  снимается **до** здоровья в `ChakraShieldEvents#onLivingHurt` (щит тратится 1:1, атрибут
  переприменяется, чтобы полоска брони шла вниз). Стакать нельзя: при активном щите каст падает с
  `jutsu.fail.shield`. На респавне — `PlayerEvent.Clone`: смерть стирает щит, смена измерения
  переприменяет модификатор (новый `Player` не наследует модификаторы). **Пул при этом пишется в NBT**
  (`shieldPoints`): раньше он жил только в памяти, и игрок, заплативший всю полоску, терял щит после
  перезахода. Модификатор — `addTransientModifier`, а транзитные модификаторы не сохраняются, поэтому
  `PlayerEvents#onPlayerLoggedIn` переприменяет его на входе; без этого очки остались бы, а полоска
  брони пропала бы, и урон уходил бы «в никуда».
  **Сколько даёт бар — решает освоение**: `ARMOUR_PER_CHAKRA_BASE = 0.15` на старте линейно растёт до
  `ARMOUR_PER_CHAKRA_MASTER = 1.0` к полному освоению (`rate = base + (master - base) * masteryLevel`).
  То есть новичок за всю чакру получает тонкую плёнку (100 чакры → 15 очков), а мастер — полноценную
  вторую полоску (~100). Платится при этом всегда вся чакра, так что на раннем этапе техника дорогая и
  скромная.
* **Призыв железного стража** (`IronGuardianAbility`, `sage_guardian`) — ванильный `IronGolem` с метками
  в `persistentData` (`SUMMON_KEY`, `SUMMON_UNTIL_KEY`). **Кастуется только в режиме мудреца**
  (`handleCost`: `NarutoConfig.sageModeEnabled` + `ninjaData.isSageMode()`, отказы —
  `jutsu.fail.sage.disabled` / `jutsu.fail.guardian.nosage`): техника лежит в ветке `SAGE`, и без гейта
  её мог поднять любой билд с узлом и 80 чакры — стена без всякой платы. **И в меню J строка видна только
  при открытом режиме**, как у додзюцу: `ComboGroup.require("iron_guardian", "sage_mode")` +
  `("katsuyu_network", "sage_mode")`, а проверку требований делает теперь `ComboGroup#isRunning` — она
  знает, что `sage_mode` не тоггл, а флаг (`INinjaData#isSageMode`), в отличие от остальных записей
  `REQUIRED`, которые идут через `ToggleState.isActive`. Эту проверку используют `JutsuScreen`
  (`requirementActive`) и `ComboGroup#resolve/#resolveForCast`; у `ComboRequirement#allows` (сейчас без
  вызовов) — тоже. **Правило общее: любая техника, которую `handleCost`/`canStartToggle` отказывается
  пускать без активного режима или глаза, обязана стоять в `REQUIRED`** — иначе строка висит в меню при
  закрытом режиме и отказывает только на касте. Так висели «Инь-Ян: Восстановление»
  (`yin_yang_heal` → `six_paths_mode`), `amenominaka` (было `rinnegan`, хотя нужен режим Шести путей) и
  `tailed_ball` (нужен любой плащ зверя: для него заведён отдельный ключ `beast_chakra`, потому что
  подходит и совершенный, и хвостатый, и разделённый). Все последствия призыва — в `events/SummonMedicineEvents`:
  срок вышел → `discard()` (без тела), цель берётся только из `Enemy` (`LivingChangeTargetEvent`), и
  **лута нет**: `onDrops` (`LivingDropsEvent`, `EventPriority.LOWEST`) чистит список для любого голема с
  `SUMMON_KEY`. Ванильный голем падает железом и маком — призванный не должен: иначе техника превращается
  в жилу с откатом. Очистка на `LOWEST` нужна, чтобы добить и лут-модификаторы пака, и снаряжение.
  XP не трогаем: голем с `setPlayerCreated(true)` его и так не даёт.
* **Второе дыхание** — тратит **всю** чакру и ставит флаг `INinjaData#isSecondBreathArmed`. Флаг
  висит, пока не прилетит **смертельный** удар: `SecondBreathEvents#onLivingHurt` (приоритет
  `LOWEST`, чтобы не отбирать спасение у других эффектов) отменяет событие, поднимает HP до
  `SECOND_LIFE_HEALTH = 10`, снимает флаг и даёт `DARKNESS` на минуту (мягкая «слепота»: ванильный
  `BLINDNESS` слепит полностью, а просили «не сильную»). КД 10 минут — через `Ability.Cooldown`.
* **Регенерация чакрой** — TOGGLE, лечит по 1 HP раз в `HEAL_INTERVAL = 10` тиков (два HP в секунду —
  быстрее любого зелья; изначальные 40 тиков оказались бесполезно медленными). С едой —
  6 чакры + 1 food point (`FoodData#setFoodLevel`) за **каждый второй хил**, то есть 1 еда на 2 HP;
  без еды — 15 чакры и без расхода еды. Раньше еда списывалась за каждый HP, и 2 HP/с съедали
  ~24 хлеба в минуту — этого хватало, чтобы за полчаса ушло девять стаков.
* **Рудокоп** — находит руды в кубе радиусом 5 и **обходит каждую жилу целиком**: BFS по соседним
  блокам **той же руды** (`Block`, не тег — чтобы две разные жилы, случайно коснувшиеся, не слились),
  поэтому жила вытаскивается и за пределами куба. **Начинает с той жилы, на которую смотрит кастер**:
  `collectVeins(level, player, tool)` сперва сеет BFS из `Targeting.lookedAtBlock(player, RADIUS)` и
  лишь потом прочёсывает куб — иначе при нескольких рудах в радиусе «в работу» уходила произвольная
  жила, иногда вообще за спиной, а чакра всё равно тратилась. Обход одной жилы вынесен в `followVein`.
  Кап — `MAX_BLOCKS = 128`. **Цена — за работу**:
  `handleCost` берёт `MIN_COST = 10`, а `performServer` списывает `PER_BLOCK = 4` за каждый блок **по
  ходу рубки** и останавливается, когда чакры не хватает (недобитая жила остаётся в земле). **Требует
  кирку в руке** (`handleCost` отказывает и не берёт чакру, если в главной руке не `PickaxeItem`), и
  каждая руда проверяется `ItemStack#isCorrectToolForDrops(state)` — то есть ломается только то, что
  эта кирка реально взяла бы (тир учитывается: каменная не возьмёт алмазную руду). Прочность тратит
  `ItemStack#mineBlock(level, state, pos, player)`, по 1 за блок; кирка проверяется **заново перед
  каждым блоком**, поэтому сломавшаяся в середине каста кирка обрывает остальное. Позиции собираются
  **до** разрушения (иначе перебор `BlockPos.immutable()` в живом уровне), ломается через
  `level.destroyBlock(pos, true, player)`.
* **Широкий прокоп** (`WideDigAbility`, TOGGLE `C B B` = `133`) — стойка, которая расширяет **каждый
  удар** в плоскость 3×3 по грани, в которую целились. Логика живёт в `WideDigEvents`
  (`BlockEvent.BreakEvent`, приоритет `LOWEST`, чтобы видеть отмену чужих защит): грань берётся у
  `Targeting.lookedAtBlock`, а если луч уже не совпадает со сломанным блоком — по наибольшему
  смещению глаз кастера от центра блока. Плоскость — восемь соседей по двум осям, **перпендикулярным**
  нормали грани. Ломается любой блок, который кастер мог бы взять этим инструментом
  (`WideDigEvents#canBreak`: блок «есть и разрушаем», и либо инструмент для него верный
  (`isCorrectToolForDrops`, тир учитывается), либо блок не требует верного инструмента вовсе — земля,
  гравий, листва). Раньше проверялся только `isCorrectToolForDrops`, и под киркой в прокоп попадал
  лишь камень; теперь рост копания шире — это ровно «копать шире», а не «камень вокруг камня». Вода и
  блоки с `getDestroySpeed < 0` пропускаются; прочность — `ItemStack#mineBlock` за каждый блок. Цена —
  `CHAKRA_PER_EXTRA_BLOCK = 2` **за каждый доп. блок** (через `masteryCost`), списывается по ходу и
  обрывает прокоп, когда чакры не хватает. Сама стойка бесплатна по тикам (`handleCost` только
  проверяет `wideDigEnabled`), а **освоение капает за каждый реально вынутый блок**
  (`WideDigAbility#creditBrokenBlock` → `MASTERY_CREDIT_PER_BLOCK = 1/32`, то есть один «каст» за 32
  блока), а не по времени удержания: стойку, которую держат в пустом туннеле, не прокачивают. `performServer`
  и `recordMastery` — пустышки. `breakingExtras` — guard от
  рекурсии: `destroyBlock` соседей не должен запускать новый прокоп. Кап `MAX_EXTRA_BLOCKS = 26`
  оставлен с запасом (текущая плоскость даёт 8). Конфиг — `wideDigEnabled`.
* **Чутьё руды** (`OreSenseAbility`, INSTANT `C C V` = `112`) — импульс на 3–6 секунд: сервер один раз
  прочёсывает загруженные секции в радиусе `10 → 26` (по освоению) и шлёт ближайшие
  `8 → 48` блоков (тоже по освоению) клиенту пакетом `ClientboundOreSensePacket`; длительность
  импульса едет тем же пакетом (`BASE_DURATION = 3 с` → `MASTER_DURATION = 6 с`). Секции сначала
  спрашиваются
  через `LevelChunkSection#maybeHas`, поэтому пустые/безрудные не перебираются. Ищется тег
  `forge:ores`; с `SPECIALS_AT = 0.5` добавляются древние обломки, сундуки/бочки/эндер-сундуки/шалкеры
  и спавнеры. Древние обломки проверяются **до** тега, чтобы на низком освоении не показываться, даже
  если пак их включает в `forge:ores`. Клиент (`ClientOreSenseData` + `OreSenseRenderer`) рисует
  проволочные кубы на `AFTER_LEVEL`: используется view-матрица, снятая `SensingEspRenderer` на
  `AFTER_PARTICLES`, depth-буфер чистится, поэтому руда видна сквозь породу; последняя секунда —
  плавное затухание. Конфиг — `oreSenseEnabled` (на публичных серверах это по сути краткий x-ray).
  **Баланс:** новичок видит только ближнюю горсть руды на пару секунд, мастер — широкую картину шахты;
  раньше при любом освоении показывались все 64 блока в радиусе 32, чем техника и обесценивала поиск.
* **Земляная стена** (`EarthWallJutsuAbility`, CHANNELED `B C V` = `312`) — поднимает из земли
  настоящую стену `WIDTH = 5` блоков шириной и до `MAX_HEIGHT = 5` высотой. Высота растёт **по ходу
  удержания**, а не только в конце: тап даёт `TAP_HEIGHT = 2` слоя, первый тик канала —
  `FIRST_HOLD_HEIGHT = 3`, дальше каждые ~10 тиков добавляется слой, к `FULL_CHARGE_TICKS = 40`
  вырастает пятый. Прицел и пять баз колонн **фиксируются на старте канала** (`beginWall`): если
  считать базу заново на каждом тике, то после первого же поднятого слоя `findBase` находит уже
  стоящий блок стены и начинает строить вторую стену поверх первой; плюс поворот головы посреди
  удержания утаскивал бы недостроенную стену за кастером. Материал берётся у грунта под базой,
  база ищется в пределах `MAX_BASE_SEARCH = 5` блоков, а ставятся только заменяемые и никем не
  занятые блоки — прицел в обрыв не создаёт висящую в воздухе землю. Цена — `CHAKRA_PER_TICK = 0.5`
  за тик, `TAP_COST = 5` за тап, КД 3 с, дальность `RANGE = 40`. КД ставится **вручную на канальном
  пути** (`handleCost` при `chargeAmount <= 0` проверяет, `performServer` регистрирует — но только
  если стена реально встала): `Ability.Cooldown` сам по себе работает лишь в INSTANT-пакете, поэтому
  раньше CHANNELED-стена не имела отката вовсе и её можно было поднимать непрерывно. Это
  **одолженная земля, а не созданный камень**: `EarthWallSavedData` запоминает, что стояло на месте
  каждого блока, и возвращает это обратно, но только если там всё ещё стоит поставленный стеной блок
  (выкопали, застроили, взорвали — мир ушёл вперёд, запись просто выбрасывается).
  * **Анимация.** Настоящий блок поставить нельзя «с анимацией», поэтому между кастом и блоком
    стоит сущность `EarthWallEntity` (`NarutoEntities.EARTH_WALL`): она спавнится на месте будущего
    блока, получает через synced data сам `BlockState` и задержку колонны, и `EarthWallBlockRenderer`
    рисует куб на `RISE_DEPTH = 2.0` блока ниже финальной точки, поднимая его к ней за
    `RISE_TICKS = 18` тиков по smoothstep. То есть блок **буквально вылезает из земли** (в начале
    анимации он внутри грунта и не виден), а не появляется плитой. Слой за слоем это даёт волну
    снизу вверх; колонны дополнительно смещены на `RISE_WAVE_TICKS = 2` тика от середины к краям.
    На том же тике, когда визуал заканчивает подъём, `EarthWallSavedData#rise` ставит настоящий блок
    (со звуком `STONE_PLACE` и облачком `CLOUD`) — сущность к этому моменту `discard()`-ится, поэтому
    двойника нет. Сущность **никогда не сохраняется** (`shouldBeSaved → false`) и не имеет хитбокса
    (`isPickable → false`): перезагруженная анимация ожила бы поверх уже поставленного блока.
    Оседает стена сверху вниз (`DECAY_TICKS = 2`) и живёт `LIFETIME_TICKS = 15 с`. `EarthWallEvents`
    тикает **каждый тик уровня**, а не раз в секунду: пока стены нет, это один поиск в пустом
    `SavedData`, зато появление и распад плавные. Блок уходит со звуком `GRAVEL_BREAK`.
  * **Без дублей.** `EarthWallSavedData#isScheduled` не даёт запланировать один и тот же блок дважды,
    когда стена дорастает: слои пересчитываются на каждом шаге удержания, и без этой проверки
    верхний слой мог бы уйти в `schedule` повторно.
  * **Незагруженный чанк** стену не трогает: запись ждёт, пока чанк вернётся (форсить загрузку ради
    пары блоков земли хуже, чем стена, которая постоит подольше). Старые сейвы без тега `risen`
    читаются как уже поднятые — стена, оставшаяся с прошлой версии, не «вырастает» заново.
* **Костер** (`CampfireJutsuAbility`, INSTANT `B C B`) — поджигает **бревно под прицелом** и ставит на
  его место `Blocks.CAMPFIRE` с `LIT = true` и `FACING` по направлению кастера (как будто поставленный
  рукой), плюс `FLINTANDSTEEL_USE` и частицы `FLAME`/`LARGE_SMOKE`. Блок ищется лучом
  `Targeting.lookedAtBlock(player, REACH = 8)` (по коллайдерам, сквозь стены не видит), а целью служит
  тег `#minecraft:logs_that_burn`, а не `#minecraft:logs`: варпед-стебель в костёр не превратится.
  Горит **одно бревно за каст** — ствол «догорает» кастами, если вести прицелом. Проверка бревна
  стоит в `handleCost` **до** списания чакры, поэтому промах (листва, стена, воздух) отказывает
  сообщением `jutsu.fail.campfire.notlog` и не стоит ничего; `performServer` ищет блок **заново**
  (между ценой и эффектом кастер мог отвернуться). `setBlockAndUpdate` сам создаёт block entity костра,
  поэтому костёр настоящий: светит, готовит еду и обогревает. Комбо `313` свободно и не является ничьим
  префиксом.
* **Огненное Дыхание** (`FireBreathJutsuAbility`, CHANNELED `C V B C` = `1231`) — струя жгучей чакры
  конусом перед кастером. `handleCost` жжёт `CHAKRA_PER_TICK = 0.5` чакры/тик, а тап (< 2 тиков) —
  пшик за `TAP_COST = 10`; урон считается не каждый тик, а раз в `DAMAGE_INTERVAL = 20` тиков, по
  существам внутри конуса (`CONE_COS = 0.55`, то есть ~±56°). Дальность и урон растут от освоения:
  `reach 4→7` и `damage 3→6` линейно по `m`. **Ничего не поджигает** — ни блоки, ни сущности: это
  отдельный тип урона `narutomod:fire_breath` (свой JSON в `data/narutomod/damage_type/`), не
  помеченный как огонь, поэтому ванильные поджог/`onFire` не срабатывают. Зато дыхание **греет**:
  * **Блоки** — мокрую губку (`Blocks.WET_SPONGE`) в конусе обжигает в сухую (`Blocks.SPONGE`), как
    печка, и **подгоняет печку**: если в прицеле до `reach` стоит `AbstractFurnaceBlockEntity`, её
    `cookingProgress` подталкивается на `FURNACE_COOK_BOOST = 2` (с упором в `cookingTotalTime - 1`,
    чтобы не перескочить готовку) и `litTime` поднимается не ниже `FURNACE_LIT_BOOST = 40` — печка
    греет и варит без топлива. Поля печки приватные, их открывает **mixin-аксессор**
    `mixin/common/AbstractFurnaceAccessor` (см. грабли про AT).
  * **Освоение** — по времени горения, а не по кастам: `MASTERY_CREDIT_PER_TICK` за каждый
    продержанный тик через `recordMasteryCredit`. Своя задержка регенерации чакры
    (`CHAKRA_REGEN_DELAY = 20`), как у кулака чакры.
* **Семейство дыханий** (`AbstractBreathAbility` + `WaterBreathAbility`, `WindBreathAbility`,
  `WoodBreathAbility`) — три дыхания, добавленные после огненного, вынесены на **общий предок**:
  конус, цена (`CHAKRA_PER_TICK = 0.5`, `TAP_COST = 10`, `CHAKRA_REGEN_DELAY = 20`), дальность
  `reach 4→7` по `m`, `CONE_COS = 0.55`, частицы и время между «касаниями» живут в базовом классе,
  а наследник задаёт только элемент: звук, частицы и что конус делает с существами и блоками.
  Огненное дыхание осталось отдельным классом (у него свой тип урона и миксин-аксессоры печки), но
  читается по тем же числам. Все три мастерятся **по времени** (`MASTERY_CREDIT_PER_TICK` каждый тик,
  `recordMastery` не переопределяется — как у огня). Общий обход — `coneEntities` (живые, кроме
  кастера и союзников) и `forEachConeBlock` (координатный обход куба вокруг конуса, позиции
  `immutable()`), поэтому ветер/вода/дерево не дублируют геометрию.
  * **Водяное Дыхание** (`C V B V` = `1232`) — ничего не жжёт: существам гасит огонь
    (`clearFire`), чуть отталкивает и **мочит сухую губку** (`SPONGE` → `WET_SPONGE`), тушит
    `FIRE`/`SOUL_FIRE` (`removeBlock`) и гасит зажжённый `CampfireBlock` (`LIT = false`). Зеркало
    огня: тот сушит мокрую губку, этот мочит сухую.
  * **Ветряное Дыхание** (`C V B B` = `1233`) — **без вреда**: сдувает живых (`Entity#push` по
    направлению взгляда + `PUSH_LIFT`, `hurtMarked`), сильнее и дальше с освоением, и убирает
    мусор в конусе — `COBWEB`, `VINE`, `TRIPWIRE` уходят через `destroyBlock(pos, true)` (паутина
    роняет нить). Частота касаний выше (`PUSH_INTERVAL = 10`), иначе толчок был бы вялым.
  * **Дыхание Роста** (`C V C C` = `1211`) — **костная мука**: каждый блок конуса, который
    `instanceof BonemealableBlock` и проходит `isValidBonemealTarget`/`isBonemealSuccess`, растёт
    через `performBonemeal`; существ не трогает. Кап `MAX_GROWTHS = 4` за импульс, иначе одно
    дыхание могло бы разом вырастить лес на склоне.
* **Расенган** — CHANNELED: `handleCost` жжёт 0.6 чакры/тик, `handleChannelling` рисует шар у руки,
  `performServer` получает число продержанных тиков и бьёт по площади спереди. Тап (< 20 тиков) —
  пшик, 60 тиков — максимум (урон 4→16, вылет 0.8→1.8). Дальше тиков больше — урон не растёт.
* **Расенсюрикен** (`RasenshurikenJutsuAbility`, CHANNELED `C B B C B V`) — тот же расенган, но
  **брошенный**: удержание стоит 1 чакры/тик, а на отпускании платится ещё `RELEASE_COST = 25`
  (специально **ниже** `UPKEEP_RESERVE` батареи — иначе кастер с полной батареей мог бы выкачать диск
  и не суметь его бросить) и в мир летит `RasenshurikenJutsuEntity`. Тап (< 20 тиков) — пшик, заряд
  от 20 до 60 тиков линейно поднимает `power` (0.7→1.0) и скорость (0.55→0.95).
  **Модели у него нет** — рисуется предметом `narutomod:shuriken`, увеличенным в **5 раз** и
  крутящимся (`RasenshurikenJutsuRenderer`, спин считается в `getSpinTicks/getPrevSpinTicks` на
  **обеих** сторонах), а «ветер» — это частицы `CLOUD`/`CRIT`/`SWEEP_ATTACK`; по той же логике
  расенган сделан частицами, а не моделью. Спрайт предмета плоский и лежит в локальной плоскости
  XY, поэтому перед спином ставится `Axis.XP.rotationDegrees(90)`: диск **ложится горизонтально**
  (нормаль вверх), а спин вокруг локальной Z идёт уже как вращение вокруг собственной оси. Без этого
  поворота сюрикен летел «колесом», стоя вертикально. Порядок важен: `Rx(90)` идёт **после** yaw и
  pitch, но **до** спина (`Ry · Rz(pitch) · Rx(90) · Rz(spin)`), иначе спин снова заваливает диск на
  бок.
  * **Попадание по живому = захват, а не взрыв.** Диск не лопается о цель, а **подхватывает её**:
    в синхронизированное поле `DATA_CARRIED_ID` (id цели, `EntityDataSerializers.INT`) пишется номер
    сущности, и **обе стороны** сами ведут диск за целью (`level().getEntity(id)`, позиция цели
    выставляется каждый тик) — по сети гонять позицию диска не нужно, поэтому `updateInterval`
    остался 10. Только сервер считает `carryTicks`, ведёт цель вперёд и вверх: `Entity#teleportTo`
    (а не `push`) на `CARRY_RISE = 0.4` блока за тик **и** на `CARRY_FORWARD = 0.45` вдоль
    `captureDirX/captureDirZ` — плоского направления полёта, снятого в момент захвата (при нулевой
    скорости — из `xPower/zPower`); `fallDistance = 0`. Телепорт, потому что игрок на
    `setDeltaMovement` просто уйдёт из захвата своим клиентом. Креатив, наблюдатели, кастер и его
    `isAlliedTo` не хватают (`canCarry` → сразу `burst`).
  * **После `CARRY_TICKS = 24` тиков подъёма** (≈10 блоков вверх и ~11 вперёд) начинается шторм: до
    `CARRY_TICKS + DETONATION_TICKS = 54` тиков каждые `BARRAGE_INTERVAL = 5` тиков в
    `BARRAGE_SPREAD = 2` блоках вокруг цели срабатывает 1–2 взрыва `BARRAGE_RADIUS = 1.6`
    (`Level#explode`, `ExplosionInteraction.NONE` — блоки не ломаются), а в конце — финальный
    `FINAL_RADIUS = 3` и `burst` с уроном `narutomod:wind_release`. Свою сторону от серии взрывов
    защищает `ExplosionEvents` (см. клона из бумажной бомбы). Если цель умерла/выгрузилась раньше —
    шторм срабатывает там, где диск.
  * Прямой удар — 14 урона (`narutomod:wind_release`, `data/narutomod/damage_type/wind_release.json`,
    как у остальных: **без JSON датапак-тип роняет сервер**), финальный `burst` — до 9 по площади с
    падением по дистанции в радиусе 4.5 и отбросом; свои (`isAlliedTo`) и кастер не задеваются.
    Пролетев 80 тиков без цели, диск лопается сам.
* **Восемь врат** — состояние `INinjaData#getGateCount` (server-only, до 8). Одна техника на оба
  действия: комбо `V B B B`, тип CHANNELED. **Тап** (и вообще `performServer` с
  `ticksActive < RELEASE_HOLD_TICKS = 10`) открывает следующее окно за `25` чакры + `15` стамины;
  **удержание последней клавиши** (`B` — третьего знака комбо; клиент вообще начинает канал только
  после `NarutoConfig.jutsuKeybindHoldThreshold = 15` тиков удержания) закрывает все открытые врата.
  Закрытие делает `handleChannelling`: при `ticksChanneled >= RELEASE_HOLD_TICKS` он зовёт `seal` и сам
  снимает канал (`setCurrentlyChanneledAbility(player, null)`), поэтому эффекты падают в момент
  срабатывания удержания, а не когда клавишу отпустят. Тап всегда значит «открыть»: проверка и оплата
  открытия живут в `performServer`, а `handleCost` лишь отсеивает тап без чакры/стамины и каст при
  `gateCount >= MAX_GATES` (в канале он бесплатен по тикам, иначе цена списывалась бы каждый тик).
  Отдельной `GateReleaseAbility` (`V B B V`) больше нет — класс удалён, а `jutsu.fail.gates_none` /
  `gates_open` использует `seal`. **На восьмых вратах запечатать нельзя**
  (`jutsu.fail.gates_open`) — единственный выход из них это смерть, и в
  этом смысл: восьмые врата рассчитаны на то, чтобы их потратить. Эффекты (`SPEED`, `DAMAGE_BOOST`,
  `DAMAGE_RESISTANCE`, `JUMP`, длительность 40 тиков) обновляются каждый тик из
  `EightGatesAbility.maintain`, вызываемого в `PlayerEvents#onEntityUpdate`. Плата — слив здоровья
  **напрямую**, раз в секунду, **квадратично** по числу врат (`DRAIN_COEFFICIENT = 0.00833 × врата²`).
  Слив идёт мимо пайплайна урона, прямо в `player.setHealth(...)` (и `player.die(...)` на смертельном
  пороге), потому что полоска здоровья рисуется половинками сердца: дробный урон визуально «не
  существует», а «нормальный» урон могли бы съесть броня, `DAMAGE_RESISTANCE` самих врат, чакра-щит
  или креатив. Остаток копится в `INinjaData#getGateBacklashCarry`, списываются только **целые**
  единицы HP. Отклик ванильного удара (вспышка через `broadcastEntityEvent((byte) 2)`, хрип,
  `DAMAGE_INDICATOR`) проигрывается вручную, а `NarutoDamageTypes.GATE_BACKLASH` (JSON в
  `data/narutomod/damage_type/` + теги `bypasses_*`) нужен только для сообщения о смерти;
  `ChakraShieldEvents` его отдельно не поглощает. Кривая привязана к двум числам: 2-е врата стоят
  0.033 HP/с (полная полоса — 10 минут), 8-е — 0.533 HP/с (~37 с жизни); между ними: 4 — 2.5 мин,
  6 — 67 с, 7 — 49 с. `EightGatesAbility.close` вызывает либо `seal` (по удержанию), либо смерть
  (`PlayerEvents#onPlayerClone`); `gateCount` в NBT не пишется, поэтому выход из игры врата тоже
  сбрасывает.
  **Освоение врат капало не за то**: `EightGatesAbility` не звал `recordMasteryCredit`, а свой
  `recordMastery` (один «каст» за тап) удалён — теперь кредит капает по тикам из `maintain` с
  `MASTERY_CREDIT_PER_TICK` (15 с = 1 каст), но только пока тело реально работает во вратах
  (`inUse`: движение, не на земле, плавание, замах/недозаряженный удар). Просто стоять под вратами
  бесполезно. `maxGates` считает `1 + round(level * 7)`, а не `1 + (int)(level * 7)`: кривая только
  приближается к единице, и floor делал восьмые врата недостижимыми в принципе.
* **Камуи** — техника-два-в-одном, различимая по способу ввода: **тап** (`chargeAmount == -1`) это шаг
  в карманное измерение `narutomod:kamui` и обратно (40 чакры, точка возврата —
  `INinjaData#getKamuiReturnLoc/getKamuiReturnDimension`, пишется в NBT, поэтому выход из игры внутри
  пустоты не запирает), а **удержание** (≥ `MIN_CHANNEL = 20` тиков, 1.5 чакры/тик) затягивает цель.
  Цель — то, во что смотрит `Targeting.lookedAtEntity(player, PULL_RANGE)` (лучи не проходят через стены),
  `LivingEntity`, кроме кастера и креативных/наблюдателей; за сам затяг ещё 30 чакры.
  **Если цель уже в кармане — это бросок наружу** (`eject`): то же удержание, но на сущность внутри
  `narutomod:kamui` не затягивает её (она уже там), а выбрасывает — затянутую **ровно туда, откуда
  взяли** (`BANISH_RETURN`), а родившуюся в пустоте (спавн-яйцо) — через **дверь кастера**
  (`casterHome`: сначала `BANISH_RETURN` самого кастера, потом `getKamuiReturnLoc/Dimension`), с
  откатом на мировую точку спавна оверворлда, если у кастера и её нет. Стоит те же 30 чакры. Без этого
  животное, заспавненное в Камуи, оттуда было не достать: `pullTarget` на такую цель молча выходил.
  **Измерение — датапак + свой генератор**: `data/narutomod/dimension_type/kamui.json` +
  `data/narutomod/dimension/kamui.json` (биом `the_void`, небо Края, `min_y=0, height=256`), а
  рельеф делает `world/KamuiChunkGenerator` (кодек `narutomod:kamui_pillars` в
  `world/NarutoWorldGen`, `Registries.CHUNK_GENERATOR`): сетка квадратных **столбов**
  `PLATFORM_SIZE = 5` с шагом `PLATFORM_PITCH = 7` (2 блока пустоты между ними) высотой
  `PILLAR_HEIGHT_LOW = 7` / `PILLAR_HEIGHT_HIGH = 8` в шахматном порядке по индексу столба
  (`pillarHeight`): соседи отличаются на 1 блок, поле проходимо и выглядит как поле столбов.
  `y = 0` — бедрок (чтобы поле нельзя было выкопать из-под кастера), выше — камень. Никаких
  пещер, руды и мобов: `fillFromNoise` кладёт блоки по координатам, остальные абстрактные методы
  `ChunkGenerator` — пустышки. **`applyBiomeDecoration` переопределён в no-op**: иначе ваниль
  декорирует `the_void` его фичами, и `minecraft:void_start_platform` вешается над точкой появления
  каменной плитой-потолком. Точка прилёта кастера — `CASTER_ARRIVAL` (0.5, `surfaceY(0,0)`, 0.5),
  цели — `TARGET_ARRIVAL` (3.5, `surfaceY(3,0)`, 0.5), обе на первом столбе; высоты берутся из
  генератора (`KamuiChunkGenerator#surfaceY`), а не пишутся числом. Спавн запрещён событием.
  Затянутое живёт по таймеру и возвращается
  **ровно туда, откуда его взяли**: координата и измерение пишутся в `entity.getPersistentData()`
  (`BANISH_TICKS` / `BANISH_RETURN` — работает и на мобах, и на игроках, и переживает сейв), обратный
  отсчёт — `KamuiEvents#onLivingTick`, который смотрит только сущности **внутри** кармана. Кастер под
  таймер не попадает. Срок хранения — конфиг `kamuiEnabled` / `kamuiTransferSeconds`.
* **Фазовое тело Камуи** (`abilities/jutsus/KamuiPhaseAbility.java`, TOGGLE `V C B`) — **отдельная
  техника**, из `KamuiJutsuAbility` фазовое тело убрано. `isActive(ninjaData)` = наличие
  `narutomod:kamui_phasing` в `toggleAbilityData` (состояние едет на клиент через NBT-снимок serializeSyncNBT, не через `@Sync`).
  `KamuiPhaseAbility#apply(player)` зовётся из `KamuiEvents#onLivingTick` (`LivingTickEvent`, **обе
  стороны**) и выставляет `noPhysics` + `setNoGravity`. **Почему именно `LivingTickEvent`, а не
  `PlayerTickEvent`:** `Player#tick()` первой строкой делает `this.noPhysics = this.isSpectator()`,
  то есть ваниль сбрасывает флаг **до** движения каждый тик; `LivingTickEvent` — внутри `tick()` после
  сброса и до `aiStep`, поэтому флаг доживает до шага. `PlayerTickEvent.END` для этого не годится
  вообще. **Спектатор:** `noPhysics` выставляется в `phasing || player.isSpectator()`, а не в `phasing`:
  иначе этот хук в том же тике возвращал спектатору коллизии, и он переставал проходить сквозь стены;
  `setNoGravity(false)` при закрытой стойке тоже не трогает спектатора, а `release` ставит
  `noPhysics = player.isSpectator()`. Управление вверх/вниз — через `mayfly`/`flying` (server-only, `onUpdateAbilities()`), а
  исходное состояние полёта сохраняется в `player.getPersistentData()` (`FLIGHT_TAG`) и возвращается в
  `release` (вызывается из `handleAbilityEnded`, из `PlayerEvents#onPlayerClone` при смерти и при
  любом тике, когда стойка уже не активна). Урон гасится в `KamuiEvents#onLivingHurt` (приоритет
  `HIGHEST`, чтобы не тратить «второе дыхание» на удар, который и так не пройдёт): исключения —
  `DamageTypeTags.BYPASSES_INVULNERABILITY` (`/kill`, пустота) и `DamageTypes.STARVE`. `release` зовёт
  `unstick` (свободное место в радиусе 2/вверх 4), чтобы выключение внутри стены не закапывало кастера.
  **Вид фазового тела** (`PhasingBroadcast` + `ClientPhasing` + `mixin/client/Phasing*`) — отдельная
  история: стойка едет всем зрителям, тело рисуется призраком, а камере отдаются спектаторские
  culling/туман/оверлеи. Подробности и грабли — в разделе «прозрачность спектатора — это не noPhysics».
* **Чакра-нить** (`ChakraThreadAbility`, CHANNELED `B B C`, 0.25 чакры/тик) — прицельный граппл.
  Зацепка берётся **один раз** на первом тике канала (`handleCost` с `chargeAmount == 0`) и живёт в
  `Map<UUID, Pull>` самого синглтона способности: сначала `Targeting.lookedAtEntity` (живая цель),
  иначе `Targeting.lookedAtBlock` (грань блока); луч упирается в первую стену, так что сквозь неё
  нить не цепляется. Дальше прицел можно уводить — нить держится за то, во что попала. Тап
  отключён (`canActivateBelowMinCharge → false`, сообщение `jutsu.channel.needed`).
  * **За блок** — кастер тянется к `BlockHitResult#getLocation()`: каждый тик
    `setDeltaMovement(направление × скорость)` + `hurtMarked = true`, скорость
    `min(1.0, 0.35 + расстояние × 0.03)`, так что 32 блока проходятся примерно за 1.6 с, а вблизи
    нет рывка. Конец — прибытие (`ARRIVE_RANGE = 1.8`), `player.horizontalCollision` (упёрся в
    стену) или потеря цели.
  * **За сущность** — `LivingEntity` (кроме кастера, `isAlliedTo`, креатива/наблюдателей) тянется к
    груди кастера со скоростью `min(0.85, 0.3 + расстояние × 0.025)` плюс небольшой подъём
    `ENTITY_LIFT = 0.06`; конец — `ENTITY_ARRIVE_RANGE = 2.0`, смерть/выгрузка цели или
    `LEASH_RANGE = 48`. Никого не телепортирует: только `setDeltaMovement`, поэтому «притянул +
    расенган» и вытаскивание моба из толпы работают без разрыва дистанции.
  * **Падение гасится** — `fallDistance = 0` каждый тик и при любом завершении, иначе выдернутый
    вверх кастер ломался бы о землю. `finish` (прибытие/стена/потеря цели) дополнительно сбрасывает
    скорость до 30 %, играет `LEASH_KNOT_BREAK`, один раз засчитывает освоение и снимает канал через
    `setCurrentlyChanneledAbility(null)`; при обычном отпускании/нехватке чакры это делает
    `performServer` (освоение в этом случае начисляет штатный STOP-путь). Частицы — `ELECTRIC_SPARK`
    по линии от `JutsuEffects.handPosition` до зацепки.
  * **Попутный фикс:** в `ServerAbilityChannelPacket` STOP теперь сравнивает
    `resourceKey.location().equals(ninjaData.getCurrentlyChanneledAbility())`, а не наоборот: канал
    может закончиться на сервере раньше, чем клиент отпустит клавиши (нить оборвалась, чакра
    кончилась), и вызов `equals` на `null` ронял обработчик.
* **Сцепление чакрой** (`ChakraAdhesionAbility`, CHANNELED `C C B` = `113`, 0.15 чакры/тик,
  конфиг `adhesionEnabled`) — медленное лазание по любой поверхности, **не копия нити**: нить
  цепляется за точку и тянет к ней (по воздуху, нужен зацеп), сцепление просто держит за стену,
  поэтому работает и в тесной пещере, где нить бесполезна. Тап отключён
  (`canActivateBelowMinCharge → false`), удержание обязательно. Каждый тик канала при
  `player.horizontalCollision` пишется только **вертикальная** составляющая:
  `setDeltaMovement(dx, climbSpeed, dz)` (горизонтальная скорость не трогается, поэтому вдоль стены
  можно ехать), `hurtMarked = true` (иначе клиент откатит) и `fallDistance = 0` — пока держишься,
  падение не копится, отпустил — считается как обычно. Скорость от освоения:
  `BASE_CLIMB_SPEED = 0.12` → `+ MASTERY_CLIMB_SPEED = 0.08` (мастер 0.20 бл/тик).
  **Движение пишется на обеих сторонах**: сервер — в `handleChannelling`, клиент — в
  `client/ClientAdhesionHandler` на `LivingTickEvent` (для **локального** игрока), потому что скорость
  игрока принадлежит клиенту и серверную поправку он затирает следующим же пакетом движения.
  `LivingTickEvent` выбран потому, что он идёт внутри `Player#tick` после сброса транзитных флагов,
  но до шага движения (как у фазового тела Камуи).
* **Адаптация тела** (`BodyAdaptationAbility`, TOGGLE `V B B` = `233`, конфиг `adaptationEnabled`) —
  стойка выживания под среду, **без урона/брони/скорости**: в воде `WATER_BREATHING` +
  `setAirSupply(getMaxAirSupply())`, в лаве/огне `FIRE_RESISTANCE` + `setRemainingFireTicks(0)`,
  в рыхлом снегу/при обморожении `setTicksFrozen(0)`. Цена зависит от среды:
  `BASE_COST = 0.2` / `LAVA_COST = 0.5` чакры/тик (не копия водяной ходьбы — та про поверхность,
  это про то, где вообще можно находиться). Эффекты выдаются короткой длительностью
  `EFFECT_DURATION = 60` и обновляются каждый тик — при выключении стойки сами истекают за пару
  секунд, снимать руками ничего не надо. Освоение — по времени (`MASTERY_CREDIT_PER_TICK` из
  `performServer`), поэтому `recordMastery` переопределён в пустоту. **Гнилая плоть:** пока стойка
  держится, адаптированный желудок её переваривает — `PlayerEvents#onItemUseFinish` после еды снимает
  `HUNGER` (`BodyAdaptationAbility.isActive`). Эффект ставит сам предмет, а событие приходит после,
  поэтому его достаточно снять; испорченная еда при этом всё равно даёт сытость.
* **Дымовая завеса** (`SmokeScreenAbility`, INSTANT `V V V` = `222`, 25 чакры, КД 20 с, конфиг
  `smokeEnabled`) — облако-сущность `SmokeCloudEntity` на 8 с, которое скрывает **всех** внутри,
  свой и чужой. Мобы внутри теряют цель (`setTarget(null)` раз в 5 тиков) и **не могут взять новую**:
  это не гонка гола с облаком, а отказ на источнике — `events/SmokeScreenEvents` отменяет
  `LivingChangeTargetEvent`, пока моб в дыму (сброс цели в `null` пропускается всегда, иначе моба
  нельзя было бы отпустить). Игрокам, кроме кастера, вешается `DARKNESS` (флаг
  `smokeBlindPlayers`, чтобы на PvP-сервере можно было оставить дым только для мобов). Облако —
  чистая сущность без модели: `SmokeCloudRenderer` пустой (нужен лишь чтобы у типа был
  зарегистрированный рендерер), клиент рисует `LARGE_SMOKE` частицами в своём `tick`. Это **не
  подмена** (та меняет местами с бревном) и **не гендзюцу** (то одна цель и перенаправление).
* **Питание чакрой** (`ChakraFeedingAbility`, CHANNELED `C V V` = `122`) — две половины.
  **Удержание** переваривает еду из инвентаря в запас: раз в `absorbInterval` тиков берётся первый
  пригодный предмет (хотбар раньше рюкзака) и уничтожается, а в `NinjaData#foodReserve` (тег
  `foodReserve`, пишется в `serializeNBT` и потому **переживает перезаход**) прибавляется
  его ценность `nutrition × (1 + 2 × saturationModifier)`. Интервал: `ABSORB_INTERVAL = 20` тиков
  (1 предмет/с) на нуле и `MIN_ABSORB_INTERVAL = 4` (5 предметов/с) на полном освоении, линейно между
  ними (`absorbInterval`). Раньше формула была `40 − 10 × освоение`, то есть на 100 % выходило 30
  тиков вместо задуманных 10: «вчетверо быстрее» не работало, а на 50 % предмет занимал 1.75 с и сотня
  предметов — три минуты. Пропускаются `canAlwaysEat`-пилюли и всё
  с вредными эффектами (гнилая плоть, сырая курица, паучий глаз…). После каждого предмета в action bar
  пишется **общий** остаток: `jutsu.chakra_feeding.reserve`. **Тап** (`ticksActive == -1` из
  `MIN_ACTIVATE`) — это **переключатель**: он кладёт `ID` в набор стоек
  (`ninjaData.getToggleAbilityData().addAbility(ID)`) и снимает его повторным тапом через
  `ToggleState.deactivate`. `isMenuControllable()` переопределён в `true`, поэтому строка в меню
  техник кликабельна: левый клик посылает `MIN_ACTIVATE` (тот же тап), правый — «отложить» технику,
  как у любой стойки. Пока стойка в наборе, её тикает общий цикл стоек, и раз в
  `FEED_INTERVAL = 5` тиков (`performServer(..., 0)`) она **плавно** тратит запас: 1 ед. голода за
  `HUNGER_COST = 1` и до 1 ед. насыщения за `SATURATION_COST = 1` (потолок `min(20, foodLevel)`).
  Раньше насыщение стоило вдвое дороже голода, и хлеб в запасе был дешевле съесть, чем переварить.
  **Насыщение заливается только вне боя и на полном здоровье** (`!player.isHurt() && health >= max`):
  ваниль тратит насыщение на регенерацию и на каждый удар, поэтому полный бар в бою превращал запас
  в бесконечный хил — хлеб уходил стаками. Голод при этом держится всегда.
  С 95% освоения (`SATURATION_REWARD_MASTERY`) стойка дополнительно держит на кастере эффект
  `MobEffects.SATURATION` (обновление раз в `SATURATION_REFRESH_TICKS = 20`, длительность 60), поэтому
  сытость и насыщенность держатся сами, а запас не тратится.
  Когда запас кончается или его не хватает даже на единицу — стойка **сама снимается**
  (`jutsu.chakra_feeding.depleted`). Чакра не тратится — цена техники это еда и время удержания;
  освоение идёт за тики удержания (`recordMasteryCredit`), тап каст не засчитывает. Пустой запас на
  включении отказывает (`jutsu.chakra_feeding.empty`), пустой инвентарь на старте удержания —
  `...nofood`, ручное выключение — `...off`.
  * **Запас еды терялся при перезаходе** (`foodReserve`): поле писали только в `serializeSyncNBT`
  (снимок для клиента) и читали только в `deserializeSyncNBT`, а в `serializeNBT`/`deserializeNBT`
  его не было вообще — на диск он не попадал, и после входа в мир запас был 0. Грабля общая:
  **`serializeSyncNBT` — это не сохранение.** Он строит снимок поверх `serializeNBT` и добавляет
  сессионные поля (гейты, режим мудреца, стойки), которые как раз не должны переживать перезаход;
  всё, что задумано как ресурс (запас, бонусы), обязано быть в `serializeNBT`/`deserializeNBT`.
* **Подавление звука** (`SilenceAbility`, TOGGLE `B B B` = `333`, 0.2 чакры/тик, конфиг
  `silenceEnabled`) — глушит шум кастера: пока стойка держится, его игровые события не доходят до
  мира, поэтому скалк-сенсоры и шрикеры молчат, а Хранитель не слышит. Единственная точка входа всех
  вибраций — `GameEventDispatcher#post(GameEvent, Vec3, GameEvent$Context)`, и
  `mixin/common/GameEventDispatcherMixin` отменяет `post` на `HEAD`, если `context.sourceEntity()` —
  игрок со стойкой. Один хук ловит и шаги, и прыжки, и удары, и установку блоков, не трогая события
  без источника (мир шумит как обычно). Refmap проверить после сборки: `post` должен уехать в
  `m_245905_` (см. `build/tmp/compileJava/mixins.narutomod.refmap.json`). **Это не дымовая завеса** (та
  скрывает визуально и на время) и **не подавление агрессии** (тут никто не теряет цель — кастера
  просто не слышат).
  * **Глухие уши мобов** — `events/SilenceEvents`: `LivingChangeTargetEvent` отменяется, если новая
    цель — «подавленный» игрок дальше `DETECTION_RANGE = 8` блоков (вплотную ещё замечают), плюс раз
    в 20 тиков сбрасываются уже взятые цели в радиусе `CULL_RANGE = 48`, чтобы погоня, начатая до
    включения стойки, тоже закончилась.
  * **`isSilenced(Player)` берёт капабилити** (`NinjaCapabilityHandler.NINJA_DATA`) и смотрит
    `toggleAbilityData` — как у `ChakraFistAbility.isActive`. Стойка — обычный TOGGLE, состояние
    состояние едет на клиент через NBT-снимок serializeSyncNBT (не через `@Sync`), но проверка идёт на сервере (события серверные).
* **Мягкая посадка** (без комбо, автоматически) — в `PlayerEvents#livingFall`: считается урон, который
  приземление всё равно отняло бы (ванильная формула `ceil(distance - 3 - jumpBoost)`), цена —
  `SOFT_LANDING_STAMINA_PER_DAMAGE = 2` стамины за единицу урона. Стамина покупает урон **до**
  здоровья, целыми очками: хватает на весь урон — падение гасится полностью (`setDistance(0)`, облако
  частиц) с задержкой регенерации 3 с; хватает на часть — эта часть гасится, а остаток отдаётся
  ванили как обычный урон (`setDistance(remaining + 3 + jumpBoost)`), и платится ровно за закрытые
  очки. Полностью скидочная посадка (бонус дерева 100 %) бесплатна. Цена пропорциональна опасности:
  4 блока — 2 стамины, 40 блоков — 74. Обработчик **только серверный** (`!player.level().isClientSide`):
  `LivingFallEvent` приходит на обеих сторонах, и клиентский проход списывал стамину локально,
  гасил падение на предсказании, а сервер всё равно наносил урон — полоска проседала «в никуда».
* **Рабочий клон** — это **не предмет и не отдельная техника**, а **режим** обычных клонов: если при
  касте комбо клонов зажать **шифт** (`ShadowCloneJutsuAbility#summoningWorkers` = `player.isShiftKeyDown()`),
  клоны выходят рабочими. Никаких предметов-катализаторов: печати крафтить не надо, чакра-печать за каст
  **не** тратится. Рабочий призыв стоит `WORKER_COST = 75` чакры и даёт **столько клонов, сколько дала бы
  сама техника** (теневой — 1→4 по освоению, чиби — 1→5, мульти — 4→10), срок жизни —
  `ShadowCloneEntity.WORKER_LIFETIME` = 1.5 минуты.
  КД у рабочих — тоже **presence-gate**, как у боевых (`hasLivingClones(player, true)`): пока живы
  рабочие этого кастера, повторный призыв заблокирован, а таймер не ставится (`registerCooldown` только
  для медитации). Медитация (`Settings#meditating`) режим ignore — она всегда медитация. Работа —
  **enum `entity/WorkerJob`** (`FARM`/`MINE`/`CHOP`/`HUNT`), выбирается по предмету в **основной** руке
  (`ShadowCloneJutsuAbility#workerJob`): кирка → `MINE`, топор → `CHOP`, меч (`SwordItem`; туда же
  `ComboSwordItem`) → `HUNT`, мотыга → `FARM`. **Инструмент обязателен**: если в основной руке нет ни
  одного из четырёх, `workerJob` возвращает `null`, и `handleCost` отказывает каст целиком
  (`jutsu.fail.workertool`) — без чакры и без клонов-«фермеров по умолчанию». Плюс **каждая смена
  открывается своим узлом дерева** (`WorkerJob#unlockKey` → `worker:farm/mine/chop/hunt`, ветка
  `LABOUR`): если инструмент подходящий, но узел смены не изучен, `handleCost` тоже отказывает, уже с
  `jutsu.fail.workerlocked`. То есть по умолчанию рабочих нет вообще, а «шахтёр», «лесоруб» и т. д.
  покупаются отдельно.
  Флаг `worker` (`DATA_WORKER`) и `workerJob` (строка в NBT) — server-side.
  Инструмент остаётся клону в **основной** руке (`ShadowCloneEntity#setWorkerTool`), а во второй руке —
  витрина факелов (см. ниже).
* Четыре смены рабочих — общий предок `entity/ai/WorkerBlockGoal` (приоритет 1): ищет ближайший блок
  своего класса **вокруг самого рабочего** (центр — `worker.blockPosition()`, не пост) в радиусе
  `searchRadius()` / ±3. `searchRadius()`: по умолчанию 8, `WorkerMineGoal` — 12, `WorkerHuntGoal` — 16,
  `WorkerChopGoal` — **24** (лесоруб специально широкий: смысл в том, чтобы быстро вырубить лес). Рабочий
  идёт к цели, берёт её (кулдаун между подходами — `SWING_COOLDOWN = 15`, скан пустой цели — 20), лут
  кладёт в мешок (`collect`, NBT `WorkerBag`).
* **Берёт по одному блоку, а не всё сразу.** `plan()` возвращает список блоков на текущую цель (обычно
  один), и гол снимает их **по одному за `TAKE_TICKS = 6` тиков** (`take`): список уходит в очередь
  `queue`, и дерево падает бревно за бревном, а не исчезает целиком за тик — это чисто «для красоты».
  Поэтому в план лесоруба входит **весь ствол сразу** (`connectedLogs` сортируется по `getY`, снизу
  вверх): верхние брёвна не обязаны быть достижимы сами по себе, их всё равно сносит по очереди.
* **Брошенные и недостижимые цели.** Если рабочий стоит (`getNavigation().isDone()`) и всё ещё дальше
  `REACH_SQR = 4` (2 блока) дольше `STUCK_TICKS = 40` тиков (~2 с, счётчик `stuckTicks`), он **бросает**
  блок — раньше висел до 300 тиков и «зависал» у дерева. Абсолютный кап — `UNREACHABLE_TICKS = 300`.
  Брошенная позиция уходит в `abandoned` на `ABANDON_TICKS = 300` и пропускается при выборе; если
  `plan()` вернул пусто (кирка не берёт блок), цель тоже уходит в `abandoned` — иначе рабочий бил бы в
  неё бесконечно.
* **Расходятся по разным деревьям.** Пока рабочий занят блоком, он его **бронирует**: статическая карта
  `CLAIMS` (`GlobalPos` → `Claim(holder, expiry)`, `CLAIM_TICKS = 1200`), а `WorkerChopGoal#claimGroup`
  бронирует **весь ствол**. `findNearest` пропускает блоки, забронированные другим рабочим, поэтому
  второй лесоруб идёт к своему дереву, а не встаёт к тому же.
* **Обход.** Когда вокруг пусто, цель не находится, и гол сам ведёт рабочего бродить: выбирает
  проходимую точку в радиусе `ROAM_RANGE = 8` (`findRoam`, до `ROAM_TICKS = 200` тиков на переход), а
  не полагается на ванильную прогулку (`WaterAvoidingRandomStrollGoal`), чей случайный шаг замолкает,
  если моб долго стоит (`getNoActionTime()`) — из-за этого рабочие и замирали. `workerHome`
  (`player.blockPosition()` места призыва) теперь чисто справочная запись о точке призыва (в NBT).
  **Навигация идёт не в сам блок, а в проходимого соседа** (`standOptions`/`isStandable`):
  у сплошного блока (бревно, камень) нет узла пути, и `moveTo` в него молча ничего не делает — рабочий
  стоит на месте. Кандидаты — 4 горизонтальных соседа цели на уровнях 0/+1/−1, отсортированные по
  дистанции до рабочего, с твёрдой опорой снизу; непустых (грядки) ведут прямо к блоку, как раньше.
  **Мест несколько, и они перебираются.** У ближнего бока ствола путь часто не строится (его загораживает
  сам ствол широкого дерева или склон), поэтому, если навигация закончилась, а до блока всё ещё далеко,
  гол берёт **следующее** место (`nextStand`) и только перебрав все — бросает цель. Последним в списке
  идёт **сам блок**: наведение прямо на него заставляет пейфайндер закончить путь в ближайшей достижимой
  точке, и рабочий упирается в ствол вплотную. Блоки, к которым подойти некуда (`hasStand`), вообще не
  выбираются целью (иначе рабочий упрётся в недостижимую жилу/бревно).
  Два прохода выбора цели: сначала `matches`, и только если ничего достижимого нет — `secondary`
  (по умолчанию пусто; так лесоруб расчищает листву, см. ниже). Подклассы задают `matches`/`plan`/`take`:
  * `WorkerHarvestGoal` (`FARM`) — спелые `#minecraft:crops`, `plan` = один блок; `take` срезает через
    `Block.getDrops(...)` + `level.destroyBlock(pos, false)` и **сразу засевает заново**
    (`CropBlock#getStateForAge(0)`).
  * `WorkerMineGoal` (`MINE`) — **только руды** `forge:ores` (обычный камень тега
    `#minecraft:base_stone_overworld` убран осознанно: рабочий «копал всё под себя», то есть просто рыл
    яму под ногами, а должен искать руду); `plan` пуст, если `ItemStack#isCorrectToolForDrops` не
    проходит (тир кирки учитывается); `take` изнашивает инструмент (`ItemStack#hurtAndBreak(1, worker, …)`
    — `mineBlock` требует **Player**, а клон им не является; кирка проверяется **заново перед каждым
    блоком**, сломалась — смена прекращается). **Копает и через камень**: у шахтёра `needsStand`
    переопределён в `false` (сплошной камень рядом — не повод бросать цель), а когда к руде не подойти,
    `WorkerBlockGoal` зовёт `clearPath` — рабочий пробивает **первый** камень перед собой на уровнях 0/1
    (саму руду `clearPath` не трогает) и `afterClear` заводит его в пробитую нишу, откуда цель становится
    достижимой. Так руда, закопанная в толще, больше не остаётся недостижимой.
  * `WorkerChopGoal` (`CHOP`) — `#minecraft:logs`; `plan` = `connectedLogs` (26-соседний BFS,
    кап `MAX_LOGS = 512`), снизу вверх; `secondary` = `#minecraft:leaves`: если достижимых брёвен нет
    (ствол заслонён листвой), лесоруб сперва срубает мешающую листву (`plan` = один лист) и тем
    открывает себе подход.
    * **План больше не теряется на прерывании.** `WorkerBlockGoal#stop` раньше чистил `queue`; из-за
      этого лут/драка посреди валки выбрасывали остаток плана, а верхние брёвна (выше ±6 сканирования)
      больше не находились — так и оставались верхушки. Теперь очередь живёт в поле гола, `canUse`
      при непустой очереди сразу возобновляет работу, `start` не требует `target`; план сбрасывается
      только если рабочего унесло дальше `ABANDON_PLAN_SQR = 64²`.
    * **Кап 512 и порядок при обрезании.** Если дерево упёрлось в кап, план берётся **сверху вниз**
      (`Comparator.reversed`), поэтому оставшееся — нижний ствол, который рабочий видит с земли и
      доберёт следующим заходом. Обычное дерево по-прежнему падает снизу вверх.
    * **Крона валится вместе с деревом.** При планировании `crown()` собирает листву в 6 шагах
      (как ванильный `LeavesBlock.DISTANCE ≤ 6`) от брёвен дерева, BFS только по листве, кап
      `MAX_CANOPY_LEAVES = 1024`; листья с `persistent=true` (поставлены ножницами) пропускаются.
      Когда падает последнее бревно плана (`take` + `plannedLogs`), `clearCrown` снимает листву
      `removeBlock(pos,false)` без дропа и эффекта. Это закрывает «плавающие верхушки» на серверах с
      `randomTickSpeed 0`, где ванильный распад листвы не срабатывает. TreeCapitator-моды делают то же
      (upward-biased connected-log search + опциональная листва + кап).
  * `WorkerHuntGoal` (`HUNT`) — **единственный, кто ещё и охотится**, поэтому он расширяет базовый гол, а
    не только задаёт блоки. Блоки: спелая `SweetBerryBushBlock` (AGE ≥ 2) и `Blocks.MELON`; `take` у куста
    собирает дропы (`Block.getDrops`) и **не выкапывает** его — ставит `AGE = 1`, как будто ягод нарвали
    руками, а арбуз просто ломает. Пшеница и прочие `#minecraft:crops` **не трогаются** — это `FARM`.
    Охота: `findPrey` берёт ближайшего `Animal` в радиусе `PREY_RANGE = 16`, кроме `TamableAnimal#isTame`
    и списка `NOT_PREY` (`wolf`, `polar_bear`, `goat`, `llama`, `trader_llama` — те кусаются, а рабочий
    не боец);
    `tick` прерывает работу по блокам, если рядом объявился зверь, идёт к нему
    (`REPATH_TICKS = 10`), бьёт `doHurtTarget` раз в `ATTACK_COOLDOWN = 20` тиков; `canContinueToUse` —
    пока зверь жив и в `GIVE_UP_SQR = 32²`; `stop` сбрасывает жертву. Свою цель он берёт **сам**, а не
    через `setTarget` (там у рабочих проходит только самозащита), поэтому ванильная система целей не
    трогается. Дропы убитого зверя перехватывает `ShadowCloneEvents#onLivingDrops` и кладёт в мешок
    (см. ниже).
* **Факелы (все смены).** У рабочего в левой руке — витрина факелов, а их запас (число копий) снимается
  с инвентаря кастера в момент призыва (`ShadowCloneJutsuAbility#copyWorkerTorches`, как стрелы для
  лука). `entity/ai/WorkerTorchGoal` — общий гол **на все** смены: когда рабочему темно
  (`level.getBrightness(LightLayer.BLOCK, …)` ниже порога) и под ногами есть место, он ставит факел,
  тратя одну копию из запаса, и продолжает смену. Так шахта и вырубка не остаются в темноте, где плодятся
  мобы; инструмент при этом остаётся в основной руке.
* `CloneFollowOwnerGoal` отказывается работать у рабочих, как и у медитирующих. **Добыча идёт в походный
  сундук** — контейнер, который живёт в данных владельца (см. ниже), поэтому он доступен всегда:
  `ShadowCloneEntity#collect` (звать из всех рабочих голов и из `ShadowCloneEvents#onLivingDrops` для
  охотника) кладёт предмет в `INinjaData#getSupplyChest()` **сразу** при подборе, а в `bag` попадает
  только то, что не влезло или когда владельца нет в сети.
  Мешок отдаётся владельцу **сразу**, без задержки: и по таймеру (`dispel` → `pop`), и когда убит
  (`die` → `pop`). Раньше по таймеру лут приходил через 30 с (`WORKER_LOOT_DELAY`,
  `INinjaData#scheduleDelayedTickEvent`) — выдача через отложенное событие и выглядела как «мешок
  пропал», поэтому от неё отказались. Убить рабочего уже не так просто, как раньше: у него 4 HP, он
  огрызается на того, кто его ударил, а собранное всё равно доходит. Если владелец не в сети — лут
  выпадает на месте клона. Мешок у каждого клона **свой** (поле `bag`, не `static`).
* **Походный сундук** (`StorageChestAbility`, INSTANT `B V C`) — **не блок и не привязан к клонам**:
  это виртуальное хранилище, которое целиком живёт в NBT игрока и переживает выход из игры. Сундук
  **один** на игрока, его нельзя потерять или «забыть» в незагруженном чанке. Техника только
  **открывает** его: `performServer` зовёт `NetworkHooks#openScreen` с `SupplyChestMenu`, `handleCost`
  бесплатен, `logInChat` выключен (это взгляд внутрь, а не каст).
  Меню регистрируется в `menu/NarutoMenus.java` (`DeferredRegister<MenuType<?>>`, `supply_chest`) как
  `IContainerFactory`: сервер пишет текущий размер сундука в extra-data окна (`buffer.writeVarInt`), а
  клиент строит по нему пустой контейнер ровно того же размера — иначе клиент и сервер разошлись бы в
  числе слотов. Экран — `client/gui/SupplyChestScreen.java` (подключается через
  `client/NarutoClientScreens#register` из `clientSetup`, т.к. в этой сборке Forge нет
  `RegisterMenuScreensEvent`).
  Рабочие пишут в контейнер **напрямую** — `ShadowCloneEntity#depositInSupplyChest` через
  `SupplyChestContainer#insert`, без координат, измерений и проверок загрузки чанка. Полный контейнер
  или офлайн-владелец → возврат в `bag`.

  **Сундук только на выдачу.** Положить в него что-либо руками нельзя: `SupplyChestMenu#clicked`
  обрабатывает клики по слотам сундука сам и знает только «взять» (`PICKUP` с пустой рукой, `QUICK_MOVE`,
  `THROW`), а всё, что могло бы положить (`PICKUP` с предметом в руке, перетаскивание, обмен с хотбаром,
  креативный клон, shift-клик из инвентаря) — просто игнорируется. `quickMoveStack` для слотов игрока
  перекладывает предметы **внутри** инвентаря (`moveWithinInventory`), а не в сундук. Смысл: сундук — это
  ящик доставки рабочих, кастер в него только смотрит и забирает.

  **Размер динамический.** `SupplyChestContainer` начинается с `MIN_SIZE = 27` слотов (три ряда —
  ровно столько, сколько показывает окно) и растёт на ряд (9 слотов) в `insert`, пока не влезет всё, до
  потолка `MAX_SIZE = 243`; размер пишется в NBT рядом с содержимым (`Size`), старые сейвы подтягиваются
  по максимальному слоту. Меню показывает фиксированные `MAX_VISIBLE_ROWS = 3` ряда: сундук заводится
  уже трёхрядным, поэтому **форма окна не меняется по мере роста** (слоты `Slot` имеют финальные
  `x`/`y`/`index`, двигать их нельзя) — всё, что выше третьего ряда, достаётся прокруткой.
  `imageHeight`, позиция инвентаря игрока и высота фона считаются от числа рядов
  (`SupplyChestMenu#imageHeight/playerInvY`), а `renderBg` режет `generic_54.png` на две части, как это
  делает ванильный `ContainerScreen`: верх — область сундука (`rows * 18 + 17`), низ — фиксированный
  блок инвентаря с source `y = 126`.

  **Стаки по 256.** Ванильный `ItemStack` не может нести больше 127: `ItemStack.save` пишет размер
  байтом, а `FriendlyByteBuf#writeItem` шлёт теги только у damageable-предметов. Поэтому контейнер свой:
  `menu/SupplyChestContainer.java` хранит на слот **шаблон** предмета с count = 1 плюс отдельный
  `int`-массив `amounts[]` (кап `MAX_AMOUNT = 256`). Ванильная синхронизация меню везёт безопасные
  шаблоны, а реальные количества едут своим пакетом `network/s2c/ClientboundSupplyChestPacket.java`
  (весь массив `int`, длина — по размеру сундука), который шлётся из `SupplyChestMenu#broadcastChanges`,
  когда снимок `snapshotAmounts()` разошёлся с последним отправленным (ловит и трату игроком, и доклад
  рабочего). **Длина массива — это и есть текущий размер сундука**: клиент по ней узнаёт, что сундук
  подрос, и тянет свой контейнер за сервером. Клиент кладёт количества в `SupplyChestMenu#clientAmounts`
  (`applyAmounts`, заодно `SupplyChestContainer#ensureSize`), а бейдж рисует
  `SupplyChestScreen` из `getDisplayAmount` — **в переопределённом `render` после `super.render`**, иначе
  иконка предмета (z=100) закрывает цифры; тултип ваниль зовёт ещё позже, поэтому он остаётся сверху.
  Из руки кастер берёт обычный ванильный стак (`CARRY_LIMIT = 64`), shift-клик высыпает в инвентарь
  столько, сколько влезет.
  В NBT контейнер пишется целиком под `SUPPLY_CHEST_TAG` (`NinjaData`), старый формат-список из
  `SimpleContainer` подхватывается `loadLegacy` — предметы не теряются.

  **Прокрутка и рост на лету.** Слот `Slot` имеет финальные `x`/`y`/`index`, поэтому сдвигать слоты
  нельзя: и позиция, и число слотов фиксируются при постройке меню. Меню держит `visibleRows` рядов
  (`SupplyChestMenu.SupplyChestSlot`) поверх `menu/SupplyChestWindow.java` — обёртки над контейнером,
  которая прибавляет к локальному индексу `offset` (кратный девяти). Прокрутка меняет только `offset`,
  а слоты остаются на месте; клиент сообщает новый ряд пакетом
  `network/c2s/ServerSupplyChestScrollPacket.java`, сервер выставляет тот же `offset` (иначе клик по
  локальному слоту `i` попал бы в чужой слот) и пересинхронирует содержимое.
  **Ключ к тому, что доступны все слоты — окно фиксированной высоты плюс стриминг размера.** Сундук
  заводится уже на `MAX_VISIBLE_ROWS` рядов (`MIN_SIZE = 27`), поэтому форма окна не зависит от того,
  сколько в сундуке лежит сейчас, и не меняется, пока он растёт: меняется только длина массива в
  `ClientboundSupplyChestPacket`. `SupplyChestMenu#getTotalRows` берёт
  `max(container.getContainerSize(), syncedTotalSize)`, а клиент в `applyAmounts` растягивает свой
  контейнер до присланного размера (`SupplyChestContainer#ensureSize`), иначе прокрутка вниз читала бы
  за концом сетки. Старое переоткрытие окна при росте (`visibleRows(...)`/`reopen`) оставлено страховкой,
  но при `MIN_SIZE = 27` уже не срабатывает.
  Экран рисует ванильную `textures/gui/container/generic_54.png`, полосу прокрутки и бейдж количества, а
  `renderBackground(GuiGraphics)` переопределён в **no-op** — именно он затемнял мир серым при открытии
  любого контейнера.

* **XP и дропы клона — владельцу/в мешок.** `events/KillCreditEvents#onLivingDeath`
  (`LivingDeathEvent`): если `event.getEntity().getKillCredit()` — не игрок, а клон или марионетка
  под гендзюцу, опыт считается через `ForgeEventFactory.getExperienceDrop` и выдаётся владельцу
  (`Player#giveExperiencePoints`). Так опыт за убийство клоном не остаётся орбами за полкарты.
  `KillCreditEvents#onExperienceDrop` (`LivingExperienceDropEvent`) точно так же забирает орбы у
  убийств **Чибаку Тенсэй** (последний источник урона — `NarutoDamageTypes.CHIBAKU_TENSEI`): шар
  убивает в 8–26 блоках над землёй, и орбы под обломками владелец обычно не подбирает. Награда та же,
  меняется только доставка. Ванильное начисление опыта (орбы) при этом не дублируется: у события
  выставляется `setDroppedExperience(0)`. А `ShadowCloneEvents#onLivingDrops`
  (`LivingDropsEvent`) переносит дропы убитого **любым** клоном (`getKillCredit() instanceof
  ShadowCloneEntity`) в тот же `collect` → походный сундук и **очищает** `event.getDrops()` (иначе мясо
  сгнило бы в поле, пока клон дойдёт до владельца). Раньше это делал только охотник
  (`isWorker() && getWorkerJob() == HUNT`), теперь — любой клон, включая боевого. Обработчик тоже
  упирается в `ShadowCloneEntity#canGatherLoot()`: **пока кастер не изучил `ability:storage_chest`,
  дропы остаются на земле** и подбираются вручную. Всё, что клон не подобрал с убийства, лежит на
  земле: его доберёт `entity/ai/ClonePickupLootGoal.java` (тоже под тем же гейтом).
  Опыт за **работу** клона идёт владельцу тем же путём — `ShadowCloneEntity#giveOwnerExperience`:
  `WorkerFishGoal` платит 1–6 за заброс (ровно как ванильный `FishingHook`), `WorkerMineGoal` —
  `BlockState#getExpDrop` руды (fortune/silk учитываются, `RULE_DOBLOCKDROPS` соблюдается). До этого
  обе цели выдавали только дроп: руда ломалась через `destroyBlock(pos, false)` и пропускала
  ванильный шаг опыта, а рыбалка просто не начисляла его. Орбы у воды/штольни владельцу всё равно
  не помочь — он обычно далеко, поэтому опыт отдаётся напрямую.
* **Великие мечи** (`ComboSwordItem`) — цепочка ударов живёт **в NBT стека**
  (`narutomod:combo`, `narutomod:combo_time`): каждый удар, попавший в окно (4–5 с), добавляет звено,
  урон следующего удара растёт (`damagePerStep`; Самехада — 0.5, Кубикирибочо — 0.75, максимум 20
  звеньев). Урон добавляется в `ComboSwordEvents#onLivingHurt` (приоритет `HIGH`) — момент удара
  единственный, когда цепочку можно прочитать и продлить до расчёта урона. Самехада дополнительно
  «высасывает» 1.5 чакры за удар. Оба меча — 2D-спрайты (`item/handheld`), 3D-модели 1.7.10 пока не
  портированы.
* **Совместимость с Better Combat — только через данные.** Better Combat 1.8.6 подхватывает модовые
  мечи по regex из `config/bettercombat/fallback_compatibility.json` (item id), а если id не подошёл —
  оружие остаётся без `weapon_attributes` (нет анимаций/хитбоксов). `bone_blade` попадает под
  `sword|blade` → `bettercombat:sword`, `katana` — под `katana`; а `kubikiribocho`, `samehada`,
  `nuibari`, `kiba`, `kabutowari`, `hiramekarei`, `shibuki` не попадали ни под один шаблон. Поэтому в
  `data/narutoaddon/weapon_attributes/` лежат явные файлы: `claymore` для Кубикирибочо/Самехады/
  Хирамекареи/Шибуки, `rapier` для Нуибари, `twin_blade` для Кибы, `hammer` для Кабутовари, `sword`
  для костяного клинка. Все они также добавлены в `data/minecraft/tags/items/swords.json`. Для нового
  меча достаточно `{"parent": "bettercombat:<тип>"}` в `data/narutoaddon/weapon_attributes/<id>.json`.
* **Щит с модовым мечом.** `ComboSwordItem#use` и `TechniqueSwordItem#use` раньше возвращали
  `InteractionResultHolder.success`, что **поглощало правый клик** и не давало
  `Minecraft#startUseItem` дойти до офхенда — поэтому с любым из модовых мечей в основной руке щит
  в левой не поднимался. Теперь оба возвращают `pass`: парирование (`ParryAbility.raiseGuard`,
  только на сервере) всё равно срабатывает, а щит поднимается как обычно. Серверная сторона
  (`ServerGamePacketListenerImpl#handleUseItem`) работает по пакету независимо от результата.
* **Сбор природной энергии и режим Мудреца.** Пул `seninMana` (float, пишется в NBT (SENIN_MANA_TAG) и едет на клиент через снимок serializeSyncNBT; `@Sync` на поле не работает) живёт
  в `INinjaData`/`NinjaData`; максимум — конфиг `maxSeninMana` (по умолчанию 100) **плюс** бонусы глаз и
  узлов `SENIN_MANA`, но только после узла `body_senjutsu`: пока техника сбора не куплена,
  `getMaxSeninMana()` возвращает 0, полоска не рисуется, пассивный приток и медитация ничего не копят
  (`AbilityUnlocks#hasSenjutsu`). Выключение всей ветки — `sageModeEnabled`. Копит `SenjutsuChargingAbility` (CHANNELED, `V B C`): **0.10/тик на нулевом освоении и 0.35/тик на полном** (`Mth.lerp` по
  `Mastery.level`, сбор — навык), **только если
  `isStill`** (на земле и `getDeltaMovement().horizontalDistanceSqr() < 0.0016`), движение прогресс не
  сбрасывает. **Вдвое быстрее в радиусе 75 блоков от священного дерева** (`isNearSacredTree`,
  `SACRED_TREE_RADIUS = 75`, расстояние считается по горизонтали до bounding box постройки). Раньше
  проверка была «стою в самом дереве» и вдобавок **сломана**: `StructureManager#getStructureWithPieceAt`
  промах возвращает не `null`, а не-null-сентинел `StructureStart.INVALID_START`, поэтому `!= null`
  было всегда истинно — бонус ×2 и сообщение «дерево ускоряет» включались по всему миру (исправлено
  18.11.2026). Проверять только через `StructureStart#isValid()`; так уже сделано в
  `ChakraSensingAbility` и `SenriganPulseAbility`.
  Поиск идёт по **загруженным** чанкам в радиусе 6 чанков через `ServerChunkCache#getChunkNow` (не
  грузит мир) и `LevelChunk#getAllStarts()`; ответ кэшируется на 20 тиков и на 8 блоков движения, иначе
  канал сканировал бы 169 чанков 20 раз в секунду. Радиус в сотни блоков брать нельзя: сетка дерева —
  24 чанка (384 блока), при 300 бонус снова стал бы постоянным. **При открытом режиме сбор запрещён** (`jutsu.fail.senin.inmode`): иначе пул
  пополнялся бы быстрее, чем тратится, и режим становился вечным. Тратит `SageModeAbility` (INSTANT, `V B V`): вход требует 50, дальше `DRAIN_PER_TICK = 0.02`,
  режим **сам гаснет на нуле** (не по таймеру): полный пул в 100 держится ~4 минуты (вход ничего не
  списывает, важно только «не меньше 50 на входе», поэтому с минимальным пулом режим живёт ~2 минуты).
  **Пока режим открыт, пул пополнить нельзя вообще** — `NinjaData#addSeninMana` отбрасывает любой
  положительный приток при `isSageMode()` (это единственная воронка: пассив, сбор, медитация клонов,
  зачарование брони — всё идёт через неё). Пассивный приток в `PlayerEvents` вдобавок сам себя выключает
  в режиме и масштабируется освоением сбора (`0.002…0.01`/тик, платок Тонери ×3). Без этого клапана
  любой приток (медитирующий клон — 0.2/тик против слива 0.02) держал режим бесконечно.
  **Прогрессия — по времени использования**, а не по кастам: `SageModeAbility` копит `recordMasteryCredit`
  из `maintain` за каждый тик режима, а расход на старте множится на `BEGINNER_DRAIN_MULTIPLIER = 12.0f`,
  так что новичок держит режим 10–20 с и лишь постепенно дотягивается до полного. **Плюшки
  открываются постепенно** по `m`: `STRENGTH_AT = 0.15`, `RESISTANCE_AT = 0.35`, `JUMP_AT = 0.5`,
  `SPEED_UP_AT = 0.6`, `STRENGTH_UP_AT = 0.6`, `REGENERATION_AT = 0.7` — до порога эффект просто не
  выдаётся. **Повторный каст закрывает режим** (то же `V B V`), а `logInChat` выключен: вход/выход не
  спамят чат.
  **Лок на повторный вход** (`narutomod:sage_reentry_until` в `getPersistentData()`, game time):
  выбивание по пустому пулу даёт 3 минуты на нулевом освоении → 30 с на полном (`Mth.lerp` по
  `Mastery.level`), а добровольное снятие — всегда ровно 15 с (флат, без освоения). Проверка живёт в
  `handleCost` **перед** проверкой пула, при отказе — `jutsu.fail.sage.reentry` с остатком секунд.
  **Счётчик превращений в жабу** теперь в `NinjaData#getSageFrogCount` (NBT `sageFrogCount`), а не в
  `getPersistentData()`: тот терялся при смерти (Forge копирует только `PlayerPersisted`), из-за
  чего «уже изученный» режим снова превращал игрока в жабу. Старый ключ
  `narutomod:sage_frog_count` читается один раз как миграция. Пока счётчик < 3, режим нельзя снять
  вручную (`jutsu.fail.sage.cannot_exit`).
  Эффекты выдаются на `EFFECT_DURATION = 200` тиков и обновляются каждый тик —
  значит, вместе с режимом они и заканчиваются; плюс `+0.5` чакры за тик и частицы `HAPPY_VILLAGER`.
  Обслуживание — `SageModeAbility#maintain`, зовётся из `PlayerEvents#onEntityUpdate` рядом с
  `EightGatesAbility#maintain`. Флаг `sageMode` (**не** пишется в serializeNBT, только в клиентский снимок serializeSyncNBT — смерть и выход из игры
  его закрывают. Полоска — `client/gui/SeninGUI`: рисуется **той же текстурой и геометрией, что и
  полоска чакры** (`ChakraAndStaminaGUI.barTypes[NarutoConfig.chakraBarDesign]`), прямо над ней, с
  зелёной заливкой (семейство частиц сенина) и подписью через `GuiUtils.centeredTextOutlined`, и
  появляется только когда есть что показывать (накоплена мана или идёт режим) — иначе пустая плашка
  была бы мусором. Добавлена в `overlays` в `NarutoInGameGUI`.
* **Костяные техники (мультитул и клинок).** `BoneMultitoolItem` бьёт по NBT-уровню инструмента:
  надбавка `ATTACK_DAMAGES = {0, 2, 3.5, 5.5, 7}` (итого 1 / 3 / 4.5 / 6.5 / 8 — только tier 4, с 90%
  освоения, равен незеритовому мечу), замах `-2.8` (медленнее меча), урон переопределён в
  `getAttributeModifiers` по стеку (в конструктор передаётся 0 как fallback). `BoneBladeItem` —
  `SwordItem(KATANA, 7, -1.9)` = 9.5 итого; надбавка `CamelliaDanceAbility#bonusDamage` = 2 + 2×освоение
  (в `ClanTechniqueEvents#cut` читается из капабилити), 25% урона идёт сквозь броню вторым ударом.
  **Темп освоения** намеренно медленный: `BoneToolsAbility#masteryGain` = 0.1×, а работа даёт 0.1 за
  блок, 0.05 за удар/вспашку (`BoneMultitoolItem.practice`). Раньше блок давал 1.0, и незерит
  получался за десять минут. **Удача мультитула растёт с освоением** (`luckFor`: 1 на 50%, 2 на 75%,
  3 на 90%, 5 на 99%), лежит в NBT `narutomod:bone_tool_luck` и отдаётся через
  `Item#getEnchantmentLevel` для `BLOCK_FORTUNE`, потому что зачаровать кость нельзя — лут-таблицы
  читают именно этот метод. **Заряды клинка** тоже растут: `BoneBladeItem#chargesFor` — 8 на нуле,
  32 на 95%, 64 на 99% (максимум кривой); `MAX_CHARGES_TAG` хранится в стеке, полоска и тултип
  читают его. Каст клинка больше не подменяет предмет в руке: пустая рука получает клинок, занятая —
  кладёт его в инвентарь (или роняет при полном), а стак алмазов остаётся стаком алмазов.
* **«Это не кирка»: инструмент решает способностями, а не классом.** `BoneMultitoolItem` наследует
  `DiggerItem`, а не `PickaxeItem`, поэтому все проверки вида `item instanceof PickaxeItem` его
  отвергали — «Рудокоп» (`OreVeinMiningAbility`), «Раскопка руды» (`OreExcavationJutsuAbility`),
  сама жила (`OreVeinEvents`) и рабочий-клон с мультитулом в руке. Теперь есть
  `util/ToolKind#isPickaxe(stack)` = `instanceof PickaxeItem || stack.canPerformAction(PICKAXE_DIG)`
  (`ToolActions`, Фордж), и все эти места спрашивают его. Мультитул объявляет
  `DEFAULT_PICKAXE_ACTIONS` в своём `canPerformAction`, так что он честно «кирка» и для техник, и для
  `workerJob` (там выбор идёт кирка → топор → меч → тяпка, поэтому мультитул получает смену рудокопа).
  Правило на будущее: проверять инструмент через `ToolActions`/`isCorrectToolForDrops`, а не через
  `instanceof` ванильного класса — иначе любой модовый инструмент с теми же действиями будет
  «не тем инструментом».
* **Гендзюцу** (`GenjutsuJutsuAbility`, `C B C`, INSTANT, 35 чакры, КД 10 с) — цель берётся
  `Targeting.lookedAtEntity(player, RANGE=24)` → `Mob` (см. грабли про `player.pick`). Состояние висит **на самой сущности**
  в `getPersistentData()` (`narutomod:genjutsu_until` = `gameTime + DURATION`, `narutomod:genjutsu_caster`),
  поэтому переживает выгрузку чанка и сейв. `events/GenjutsuEvents` держит поведение: каждый тик
  сбрасывает недопустимую цель, раз в секунду назначает ближайшего другого моба (`findVictim`, радиус 16)
  и сыплет `WITCH`. Ключевое — `LivingChangeTargetEvent`: пока иллюзия держится, смена цели на игрока
  **отменяется** (а `newTarget == null` пропускается, иначе жертву нельзя было бы отпустить). Из целей
  исключены `Player`, `ShadowCloneEntity`, другие жертвы и всё, с чем моб и так `isAlliedTo`.
  **Приручение**: если цель — `TamableAnimal` (волк/кошка/попугай), которого держит не другой игрок, то
  гендзюцу заодно **делает его питомцем кастера** и надевает поводок (`tame`, `setLeashedTo`), а сам
  эффект иллюзии остаётся как был. То есть собакой можно «приручить» через гендзюцу: после каста она
  своя, следует за кастером и её можно сажать, как любого ванильного питомца. Занятых чужих питомцев
  не трогает (`tryTame`).
* **Порог гендзюцу по ХП** (`GenjutsuJutsuAbility#hpCap`): цель берётся, только если её
  `getMaxHealth()` не больше `кастер.getMaxHealth() × hpCap`. Кривая по освоению гендзюцу —
  0.75 → 3.0 (×100% HP кастера на первом касте, ×300% на максимуме), линейно. Додзюцу множат **всю**
  кривую: шаринган ×4/3 (100%→400%), риннеган ×5/3 (125%→500%). При `masteryEnabled=false` освоение
  считается полным (сразу ×300%), иначе сервер без освоения застрял бы на 75%. Проверка в
  `handleCost` (с сообщением `jutsu.fail.genjutsu.toostrong` и без списания чакры), а при удержании
  и массовом касте — фильтром в `findTargets`/`findPlayerTarget` (молча, каждый тик).
* **Таймер над жертвой видит только кастер** (21.11.2026). Теги гендзюцу живут в
  `getPersistentData()` и на клиент не синкаются, поэтому время передаётся отдельным пакетом:
  `network/GenjutsuBroadcast` → `ClientboundGenjutsuTimerPacket` шлётся **только кастеру** при
  `apply` (полная длительность) и `clear` (0), а `events/GenjutsuSyncEvents` повторяет остаток на
  `PlayerEvent.StartTracking` — так таймер возвращается после релога, смены измерения и выхода из
  зоны видимости. `client/ClientGenjutsu` хранит `entityId → gameTime окончания`, считает остаток по
  клиентскому времени уровня и форматирует `m:ss` (`<10 с` — красным). Рисуется это **ванильным
  неймтейгом**: в `RenderEvents#renderNameplateEvent` для `Mob` с записью ставится
  `setContent(...)` + `setResult(ALLOW)`. `ALLOW` здесь обязателен: `EntityRenderer#render` постит
  `RenderNameTagEvent` **до** проверки `shouldShowName`, а у обычного моба без кастомного имени её
  результат false, и без `ALLOW` тег бы просто не нарисовался. У остальных клиентов записей нет,
  поэтому они не видят ничего. Новых миксинов не потребовалось.
* **Длительность от глаз: Шаринган ×2→×3, Риннеган ×3→×5** (21.11.2026). Раньше было плоско
  ×2/×5 независимо от прокачки глаза. Теперь `GenjutsuJutsuAbility#eyeDurationMultiplier` берёт
  **освоение самого глаза** (`Mastery.level(ninjaData, SharinganAbility.ID/RinneganAbility.ID)`,
  они качаются удержанием стойки) и линейно ведёт множитель: `SHARINGAN_DURATION_START 2` →
  `SHARINGAN_DURATION_MAX 3`, `RINNEGAN_DURATION_START 3` → `RINNEGAN_DURATION_MAX 5`. При
  `masteryEnabled=false` глаз считается полным (×3/×5) — как и в `hpCap`. Множитель применяется
  поверх `Mastery.durationFactor` самой гендзюцу и удержания печати.
* **Риннеган ломает разум в конце иллюзии** (21.11.2026). Если гендзюцу наложено при открытом
  Риннегане, на жертве ставится `narutomod:genjutsu_rinnegan` и выдаются `DAMAGE_BOOST` II и
  `MOVEMENT_SPEED` I на всю длительность. Когда срок выходит **естественно**, `breakUnderRinnegan`
  снимает ванильный дроп опыта (`skipDropExperience`, иначе моб, которого когда-то бил игрок, ещё и
  рассыпал бы орбы), убивает моб (`Mob#kill` — лут-таблица работает) и отдаёт кастеру
  `ForgeEventFactory.getExperienceDrop(...) × 3`. Проверяются `RULE_DOMOBLOOT` и
  `shouldDropExperience`. Досрочное снятие Каем и смерть от чужой руки (`LivingDeathEvent`) тег
  снимают и моб **не** умирает от гендзюцу — смерть только по естественному истечению. Флаг
  передаётся и вексам эвокера (наследуют глаз хозяина). `Kotoamatsukami`/`RinneganPrison` зовут
  3-аргументный `apply` и остаются без этого эффекта.
* **Переселение разума** (`MindTransferAbility`, `C C B V B`, CHANNELED-зарядка без upkeep'а, 35 чакры
  за выстрел, КД 30 с) — переписано с «канала-заморозки» на **снаряд + сессию**.
  `entity/jutsuprojectile/MindTransferProjectileEntity` летит по прямой (`SPEED = 0.85`, `RANGE = 24`,
  ~29 тиков, частицы `PORTAL`/`END_ROD`), урона не наносит, `canHitEntity` — только `LivingEntity`.
  Попадание идёт в `abilities/mindtransfer/MindTransferManager#hit`: отказ, если цель — сам кастер,
  союзник (`Friends.isOwnSide`), свой питомец (`OwnableEntity#getOwnerUUID`) или уже занятое тело;
  тогда — `miss`: слепота и Slowness II на 50 тиков + **укороченный КД 200** (через
  `Mastery.reduceCooldown`, кладётся прямо в `getCooldownEvents`). Промах по блоку и истечение
  дальности — тот же `miss`. Успех — `begin` (**морф, как в моде Identity**, а не управление мобом):
  моб **изымается из мира** (`mob.save(tag)` → `discard`, тег лежит в сессии), в точке кастера
  спавнится `entity/MindBodyDummyEntity` (манекен тела, `Mob` без ИИ, **1 HP**; рисуется
  `client/renderer/entity/MindBodyDummyRenderer` моделью игрока со скином кастера, а удар по нему
  **сразу возвращает разум**; **живёт не дольше вселения**: `setExpiresAt(now + duration + 40)`,
  `ExpiresAt` в NBT, в `tick` — `discard` по истечении или если `MindTransferManager.isDummyBound`
  ложно, поэтому осиротевшие клоны (краш, выгруженный чанк, старый сейв) сами растворяются за
  пару тиков), инвентарь кастера уезжает в сессию + в `getPersistentData()`
  (на случай краха) и очищается, а игрок телепортируется в точку тела. **Снаряжение тела переезжает
  вместе с телом**: после `clearContent()` все `EquipmentSlot` жертвы копируются кастеру
  (`setItemSlot`), поэтому лопата зомби/арбалет разбойника/броня реально в руках и в слотах, а
  `HengeRenderEvents#syncPose` перекладывает их на stand-in моб, чтобы модель их рисовала; оригиналы
  остаются в теге жертвы, при выходе `Inventory#load` чистит выданное (без дублей). Модификаторы
  атрибутов в `applyMorph` считаются **от base value** (а не `getValue`) — иначе скопированное
  снаряжение учитывалось бы дважды (сразу в разнице и на следующем тике как модификатор предмета).
  Дальше он **сам и есть моб**:
  игрок остаётся `Player`, поэтому камера, WASD, спринт, прыжки, плавание, бой и анимации — ванильные.
  `MindTransferManager#applyMorph` навешивает транзитные модификаторы атрибутов (MAX_HEALTH, ARMOR,
  ARMOR_TOUGHNESS, KNOCKBACK_RESISTANCE, ATTACK_DAMAGE, MOVEMENT_SPEED с клампом ×0.5..×2,
  STEP_HEIGHT), ставит здоровье тела, а летающим (`FlyingMob`/`FlyingAnimal`/блейз/векс/мышь/аллей/
  визер) выдаёт `mayfly`, водным — WATER_BREATHING, огненным — FIRE_RESISTANCE. Сессия живёт
  `controlTicks = 400 × (1 − 0.75 × min(1, maxHealth/100))` (60..400 тиков). Пока она жива,
  `LivingTickEvent` платит освоение (`1/300` каста за тик), `ServerTickEvent` следит за дедлайном и
  смертью кастера. **Внешность**: `ClientboundMorphPacket` рассылается `TRACKING_ENTITY_AND_SELF`
  (и повторно в `PlayerEvent.StartTracking`), клиент кладёт тип/имя/макс. HP в `client/ClientMorphData`;
  `client/renderer/HengeRenderEvents` (та же система, что у Хенге) рисует в месте игрока stand-in моб
  с его моделью, позой и анимацией ходьбы; `util/MorphScale` + `mixin/common/PlayerDimensionsMixin`
  масштабируют хитбокс и высоту глаз по высоте тела (`height/1.8`, 0.4..4.0), а `ClientMorphData`
  правит клиентский MAX_HEALTH, чтобы HUD показывал сердца тела. Первое лицо — без рук
  (`RenderHandEvent` отменяется). **Оверлей**: `client/gui/MindTransferHud` рисует виньетку
  (`textures/gui/mind_vignette.png`, радиальный градиент, alpha растёт по мере истечения срока и
  пульсирует в последние 5 с) и **занимает полосу опыта**: ванильный `EXPERIENCE_BAR` отменяется
  (`RenderGuiOverlayEvent.Pre`), на его месте (y = height−29, ширина 182) рисуется зелёная полоска
  остатка, а в слоте уровня — секунды; в последние 5 с краснеет. Так таймер физически не может лечь
  на сердца, сколько бы рядов HP ни было у тела. Таймер приходит `ClientboundMindTimerPacket`
  (раз в 10 тиков, только кастеру), клиент тикает его сам, но **на паузе не тикает**
  (`Minecraft#isPaused` — интегрированный сервер тоже стоит). **Опыт в чужом теле не начисляется**:
  `MindTransferManager` отменяет `PlayerXpEvent.XpChange` и `LevelChange`, пока `isControlling`
  (иначе убийства телом моба давали бы халявные уровни). Умение тела — ПКМ **по воздуху**: `MindMorphClient` шлёт
  `network/c2s/ServerboundMindAbilityPacket`, сервер (кулдаун 20 тиков) зовёт
  `abilities/mindtransfer/MindBodyAbilities`: крипер — взрыв, эндермен — телепорт по рейкасту в
  безопасную точку, гаст/блейз/визер/дракон/снеговик/ведьма/лама/векер — снаряды/клыки, варден —
  соник-бум, страж — луч, шалкер — пуля, остальные стрелки — стрела/трезубец. Ориентир по способностям
  и `FlightHelper` — мод `identity-2.9.2` (декомпилирован в `tmp/identity_src`).
  **Пассивные черты тела** выдаются только те, что перечислены (`flies`, `breathesWater`,
  `isFireProof`, `fallsSafely`, `climbsWalls`, `walksOnLava`, `onMeleeHit`); всё остальное —
  атрибуты и снаряжение, а поведение остаётся игроцким. Водное дыхание и огнестойкость спрашиваются
  у самого тела (`canBreatheUnderwater`, `fireImmune`), поэтому даром получают рыбы/дельфины/
  спруты/стражи/аксолотли/черепахи/лягушки и **все нежити** (база `LivingEntity` отвечает true на
  `MobType.UNDEAD`), а также блейз, гаст, магма-куб, шалкер, страйдер, векс, варден, визер, визер-
  скелет, зоглин, зомби-пиглин и дракон. Иммунитет к урону падением берётся из тега
  `#minecraft:fall_damage_immune` (коты, куры, попугаи, мыши, слизни, шалкеры…), а не из списка классов.
  **Лазание по стенам** — не атрибут: в ваниле это `Spider#onClimbable` (флаг ставится из
  `horizontalCollision`), поэтому тело паука/пещерного паука теперь отвечает на него через
  `mixin/common/MobBodyTraitsMixin` (сервер) и `mixin/client/MobBodyTraitsClientMixin` (клиент).
  Там же **ходьба по лаве** (`LivingEntity#canStandOnFluid` → true для лавы у тела страйдера;
  коллизия сама делает поверхность твёрдой) и **мягкое падение** (`calculateFallDamage` → 0).
  **Тип моба** (`LivingEntity#getMobType`) на сервере отдаётся от тела: нежить не травится и
  лечится от урона, зомби-тело получает больше от «Небесной кары», паучье — от «Погибели членистоногих»,
  тело иллигера слушается вололо векера.
  **Удар телом** (`MindTransferManager#onMorphedMelee` → `MindBodyAbilities.onMeleeHit`) накладывает
  эффекты, которые в ваниле живут в `doHurtTarget` моба: пещерный паук и пчела — яд (по сложности),
  кадавр — голод (только пустой рукой), визер-скелет — иссушение, железный голем — подброс цели.
  Урон и зачарования идут через атрибуты игрока и работают сами. Стрелковые тела стреляют обычной
  стрелой; у странника она с замедлением, а визер-скелет намеренно **не** стрелок (его умение — меч
  и иссушение).
  **Не выдаётся намеренно:** чувствительность к воде (снеговик, блейз, эндермен, страйдер) и горение
  фантома на солнце — это ослабления, а не умения; если нужен полный паритет, их надо добавлять
  отдельно (`isSensitiveToWater` в `LivingEntity#aiStep`).
  Выход — повторный каст (в `handleCost` при `MindTransferManager.isControlling`), удар по манекену,
  дедлайн, выход из игры, смена измерения, вход после краха. **Смертельное попадание по телу не убивает
  кастера**: `LivingDamageEvent` (если урон после брони ≥ текущего HP) отменяется, а выброс ставится в
  `PENDING_EJECT` и выполняется в `ServerTickEvent.END` — **на тик позже**, чтобы отброс от удара
  успел отыграть на теле в точке боя, а не на реальном теле после телепорта (в `end` после `goHome`
  ещё и обнуляются `deltaMovement` и `fallDistance`). Вселение сворачивается с `EndReason.EJECTED` —
  игрок возвращается к своему телу с сохранённым прежним HP; `LivingDeathEvent`-путь
  (команды/другие моды, пишущие HP напрямую) тоже перехватывается `ejectOnDeath` (там выброс сразу).
  **Тело при этом погибает**: `restoreVictim` ставит ему сохранённое из тега здоровье явно (на случай
  клампа при загрузке), а при `EJECTED` добивает `genericKill` — лут/смерть как у обычного моба; при
  таймауте/выходе/ударе по манекену тело остаётся живым.
  **Крипер — не исключение**: его ПКМ (`MindTransferManager#detonateBody`) запоминает точку тела,
  ставит флаг `BODY_DESTROYED`, взрывает `level.explode(player, ..., ExplosionInteraction.BLOCK)` —
  **блоки ломаются** (BLOCK, не зависит от mobGriefing), **источник — сам кастер**, поэтому бласт его
  не задевает и не подкидывает (взрывается тело, не разум) — и кладёт выброс в `PENDING_EJECT`.
  `BODY_DESTROYED` заставляет `end` **не восстанавливать** тело. Манекен-клон от взрывов защищён
  (`ignoreExplosion` → true). Всё сворачивается в
  `MindTransferManager#end`: снимаются модификаторы и полёт/эффекты, возвращаются инвентарь, слот и
  здоровье, манекен `discard`, **тело моба восстанавливается из тега в точке, где разум его покинул**,
  игрок телепортируется домой (кроме смерти и смены измерения), клиентам уходит пустой морф-пакет.
  Морф-пакет кастеру шлётся **напрямую** (`sendToPlayer`) плюс трекинг-игрокам, а у клиента есть
  сторож: если таймер не обновлялся > 100 тиков (пакеты идут каждые 10), локальная запись морфа
  снимается сама. **Высота камеры/хитбокс клиента идут через штатный размер-пакет**, а не через
  морф-карту: при старте кастеру шлётся `ClientboundSizePacket(EntitySize.get * morphScale)`, при
  выходе — `ClientboundSizePacket(EntitySize.get)`, и `ClientSizeData` сам вызывает
  `refreshDimensions` (камера, глаза, дистанция F5). `MorphScale.of` на клиенте теперь всегда 1 —
  клиент не должен складывать два источника масштаба; на сервере `MorphScale` берёт масштаб из
  сессии. При старте `MindTransferHud` 6 секунд показывает **две строки** по
  центру сверху («Тело: %s» и «ПКМ по воздуху — умение тела · повторный каст — вернуться»), а
  экшен-бар теперь короткий («Разум перенесён в %s.»), чтобы не уезжать за экран.
  При смерти кастера инвентарь возвращается **до** `dropAllDeathLoot` (хук `LivingDeathEvent`), поэтому
  вещи выпадают как обычно; после краха инвентарь поднимается из `getPersistentData` на логине.
  Игроки-жертвы и дракон пока отклоняются (`toostrong`): первого нельзя вынуть из тела, второго —
  собрать обратно.
* **Чувство чакры** (`ChakraSensingAbility`, `C B C C`, CHANNELED) — одна техника, два чтения по способу
  ввода. **Удержание** — собственно сенсорика (`0.3` чакры/тик, но с **доп. скидкой освоения** до `×0.2`:
  `SENSE_COST_MASTERY_DISCOUNT = 0.8` поверх общего `masteryCost`, так что новичок жжёт много, а мастер
  почти ничего); **тап** — **ночное зрение**, кастуется как тумблер (повторный тап гасит) и жрёт
  `sensingNightVisionChakraPerSecond` (1/с; со скидкой освоения `0.9` на высоком `m` почти бесплатно)
  в `maintain` (вызов из `PlayerEvents#onEntityUpdate`), гаснет само на нуле чакры. Эффект выдаётся на
  `NIGHT_VISION_EFFECT_TICKS = 20*20` и снимается в `stopNightVision`: короткий/мигающий эффект заставлял
  HUD мерцать, поэтому и запас длительности, и явное снятие при выключении.
  **Постепенное проявление (пороги `m`).** Каждая категория сначала идёт как **облако мелких частиц**,
  видимое сквозь стены и сначала тусклое/редкое, а по мере роста освоения частиц становится всё больше —
  но **потолок — это `MAX_VISIBLE = 0.45`**: тело существа аддон больше не рисует никогда, это работа
  бьякугана. Раньше на пороге `*_ESP_AT` категория «разрешалась» в настоящую модель моба сквозь стены
  (`drawBodies` с `RenderSystem.clear(GL_DEPTH_BUFFER_BIT)`), и за 0.3 чакры/тик чувство чакры
  переигрывало глаз — от этого отказались: `drawBodies`/`MAX_MODELS` удалены, альфа оболочки снижена до
  `0.10…0.22`, `MIN_VISIBLE = 0.05`. Частицы
  сидят **на самой модели**, а не на AABB: `SensingEspRenderer#shapePoints` один раз прогоняет
  `EntityRenderer#render` существа в `ShapeCapture` (свой `VertexConsumer`, которому важны только
  позиции), собирает вершины после всех трансформаций позы/анимации, скругляет их до 0.01 и убирает
  дубли. Поэтому оболочка обводит голову, лапы, меч в руке — моба видно «кто это», а не просто пятно
  рядом. Рисуется не больше `MAX_SHELLS = 24` оболочек (ближайшие) и не больше
  `MAX_MOTES_PER_ENTITY = 120` точек на существо (`stride`), доля точек растёт с `intensity`.
  Если рендерер существа отказался работать вне обычного прохода (или моб невидим), остаётся старый
  fallback по граням AABB. Пороги (переименованы `*_ESP_AT` → `*_FULL_AT`):
  животные (`ANIMALS_OUTLINE_AT = 0` → `ANIMALS_FULL_AT = 0.15`), враждебные (`HOSTILE_OUTLINE_AT = 0.30`
  → `HOSTILE_FULL_AT = 0.45`), игроки (`PLAYERS_OUTLINE_AT = 0.60` → `PLAYERS_FULL_AT = 0.80`), структуры —
  `STRUCTURES_AT = 0.90`. Шкала `intensity(...)` линейна между порогами и идёт от `MIN_VISIBLE` до
  `MAX_VISIBLE`. Категория считается на клиенте по типу: `Player` → игрок, `Enemy` → враждебный, всё
  остальное живое → животное. Цвет частиц: зелёный/красный/голубой соответственно.
  **Рендер — целиком клиентский, двумя классами.** `client/ClientSensingData` каждый клиент-тик собирает
  `Map<LivingEntity, Float intensity>` в радиусе из синка `NinjaData#sensingRadius` (идёт на клиент через NBT-снимок serializeSyncNBT, в serializeNBT не пишется; `@Sync` не работает) и `Mastery`, а при отпускании техники **не гасит картинку сразу**, а плавно растворяет её за
  `FADE_OUT_TICKS = 20` тиков (в это время оболочка просто тускнеет по альфе).
  Рисует `client/renderer/SensingEspRenderer` на **`RenderLevelStageEvent.Stage.AFTER_LEVEL`** (единственная
  точка, где можно чистить depth-буфер, не ломая прозрачность/погоду). Тонкости: pose stack события на
  `AFTER_LEVEL` — это **проекция**, а не вид; **вид снимается на `AFTER_PARTICLES`** (`VIEW` из
  `event.getPoseStack().last().pose()`) и переиспользуется, потому что `Camera#rotation()` — это
  camera→world, то есть обратная матрица, и точки уезжали. На `AFTER_LEVEL` modelview временно ставится
  в identity (`RenderSystem.getModelViewStack()` → `pushPose/setIdentity/applyModelViewMatrix`, потом
  `popPose`). Частицы — билборд-квады `POSITION_COLOR` с выключенным depth-test; тела мобов обычное
  чувство **больше не рисует** (см. выше: `drawBodies`/`MAX_MODELS`/`clear(GL_DEPTH_BUFFER_BIT)`
  удалены, `LightTexture.turnOnLightLayer()` остался только у бьякугана). `VIEW`/`hasView` отдаются
  наружу — той же матрицей пользуется `OreSenseRenderer` для кубов руды. `client/gui/SensingGUI` рисует маркеры структур как
  HUD-иконки (та же проекция, что маркер подмены) и тоже множит альфу на `getFade()`. Радиус —
  `BASE_RADIUS = 16` → `NarutoConfig.sensingRadiusMax` (по умолчанию **96**, шесть чанков) линейно от `m`.
  Структуры ищет **сервер** в загруженных чанках (`ChunkAccess#getAllStarts`, радиус в чанках) и шлёт
  `ClientboundSensingPacket` раз в 20 тиков (пустой пакет — при отпускании). Прежний хак с ванильным
  глоу-флагом (`EntityAccessor` + `setSharedFlag(6, ...)`) **удалён** — его заменил собственный рендер.
* **Возврат клонов** (`CloneRecallAbility`, `V C C`, INSTANT, 30 чакры, КД 5 с) — собирает всех **своих**
  клонов (`isOwnedBy`, кроме медитирующих) в радиусе `CALL_RANGE=256` обратно к кастеру: ищет свободное
  место кольцами вокруг него (`findAll`-цикл `findArrival` с `noCollision`), телепортирует, гасит навигацию
  и цель. Клон в **незагруженном** чанке не находится (сущности там нет) — зов дотягивается лишь до
  загруженного мира. Комбо сменилось с `C B V` (`132`) на `V C C` (`211`): `132` уже занято водяной
  пулей, из-за чего зов вообще не регистрировался в `COMBO_MAP` и был некрафтуем.
  **Доступных клонов проверяет `handleCost`** (`hasClones` → `jutsu.recall.none`), а не только
  `performServer`: иначе каст без единого клона списывал 30 чакры и ставил КД 5 с за сообщение
  «некого звать». `performServer` пользуется тем же `findClones`, поэтому список не расходится.
* **Чакра-батарея** (`item/ChakraBatteryItem`, `stacksTo(1)`) — 500 чакры в NBT стека
  (`Chakra`), привязка к первому владельцу (`Owner` UUID + `OwnerName` для подсказки). ПКМ — забрать до
  50, ПКМ+Shift — долить до 50; чужому владельцу отказывает `jutsu.fail.battery.owner`. Привязка живёт
  в NBT самого предмета, поэтому переживает смерть и сундуки; `isFoil` включается при заряде > 0.
  **Батарея сама питает поддерживающие техники** — `ChakraBatteryItem.fuelUpkeep(player, ninjaData)`
  зовётся в **двух** местах обслуживания: в цикле тогглов (`NinjaCapabilityHandler#onPlayerUpdate`,
  один раз на тик перед `handleCost`) и в канальном апкипе (`NinjaData#updateDataServer`, рядом с
  `handleCost`). Работает как **резервный бак**: если своя чакра упала ниже `UPKEEP_RESERVE = 30`, из
  батарей в инвентаре в пул переливается до `UPKEEP_TOP_UP = 50` (клампится по свободному месту), и
  техника платит из пула как обычно. Поэтому батареи тратятся примерно со скоростью техники, а не
  залпом, а мгновенные касты из батареи **не** финансируются — только поддержание. Батарея без
  владельца при этом привязывается к тому, кто её «съел», как при первом ПКМ; чужие пропускаются.
* **Хенге** (`HengeJutsuAbility`, `V C V`, INSTANT, 30 чакры, КД 5 с) — личина на 1 минуту. Цель —
  любое **живое существо**, в которое смотрит кастер (`Targeting.lookedAtEntity`): другой игрок
  (копируется скин) или моб (копируется модель). Клоны (`ShadowCloneEntity`) в цели не берутся — они
  сами чей-то облик. Сервер пишет `hengeTarget` (UUID игрока, строка) **или** `hengeEntityType`
  (реестровый id моба, напр. `minecraft:cow`), плюс `hengeName` — все три идут на клиент через
  NBT-снимок serializeSyncNBT (HENGE_*_TAG), а не через `@Sync`; `hengeTicks` (server-only, **не**
  в NBT — выход из игры личину снимает).
  **Фактически:** `syncGlobally` на полях `NinjaData` не срабатывает — sekclib регистрирует
  `AddonNinjaData`, а поля лежат во вложенном `NinjaData`, поэтому NBT-снимок уходит только
  владельцу. Для чужих клиентов добавлен `HengeBroadcast` + `ClientboundHengePacket`: сервер раз в
  5 тиков сравнивает три строки и рассылает `sentToTrackingAndSelf`, а `HengeSyncEvents` досылает
  состояние при `StartTracking`, логине и смене измерения. Клиент пишет строки в капабилити
  **целевого** игрока (`client/ClientHengeSync`), поэтому `HengeRenderEvents`,
  `PlayerDimensionsMixin` и `FrogState.wearsFrogForm` работают для всех, а не только для владельца.
  `isHenged()` истинно, если заполнен любой из двух (target/entityType). Повторный каст снимает
  личину без цели. Клиент (`client/renderer/HengeRenderEvents`, FORGE-шина) в `RenderPlayerEvent.Pre`
  **отменяет ванильный рендер** и рисует вместо него либо копию игрока, либо моба:
  * **игрок** — тот же ванильный `PlayerRenderer` через свою копию (`HengePlayerRenderer extends
    PlayerRenderer`) с переопределённым `getTextureLocation`; так сохраняются броня, предметы, элитры
    и слои. Копий две (wide/slim): скин и модель берутся у **цели** (`PlayerInfo#getSkinLocation/
    getModelName` из `getConnection()`, иначе сущность в уровне, иначе `DefaultPlayerSkin`), поэтому
    худая цель рисует широкого кастера худым. Ник подменяется в `RenderNameTagEvent#setContent`.
  * **моб** — держится stand-in сущность нужного типа (`EntityType.byString(...).create(level)`,
    кэш `fakeMob`/`fakeMobType`/`fakeMobLevel`), ей выставляется поза кастера в `syncPose` (позиция,
    `yRot/xRot/yHeadRot/yBodyRot`, `tickCount`, `walkAnimation.update`) и рисуется её **собственным**
    ванильным рендерером (`getEntityRenderDispatcher().getRenderer(mob)`) в точке игрока. Stand-in
    создаётся на клиенте и никогда не тикает — поэтому позу и махи руками переносим руками. Имя —
    `setCustomName(hengeName)` + `setCustomNameVisible`, дальше ваниль рисует нам-тег.
  Рекурсия в собственный хук гасится флагом `rendering`. Контекст рендера для `bakeLayer` игрока
  приходит из `NarutoRenderEvents#addLayers` (MOD-шина) в `HengeRenderEvents#setContext`.
* **Броня с бонусами** (`item/armor/NarutoArmorItem$Bonus`, `events/NarutoArmorEvents`) — броня мода
  даёт не только защиту: `Bonus(chakraCapacity, maxHealth, chakraRegenPerSecond)` вешается на предмет
  через `setBonus(...)` (у головных повязок — регенерация, у масок АНБУ — запас чакры, у бронежилетов
  и плаща Акацуки — здоровье/чакра), показывается в подсказке предмета (`appendHoverText`) и
  суммируется каждый тик (server-only `LivingTickEvent`) по `player.getInventory().armor`. Чакра идёт
  в **отдельное** поле `INinjaData#getArmorChakraBonus` (складывается с `chakraCapacityBonus` от
  медитации, оба прибавляются в `getMaxChakra()`), здоровье — через `AttributeModifier` на
  `Attributes.MAX_HEALTH` с фиксированным UUID. Модификатор **перестраивается только когда сумма
  изменилась**, а факт применения кэшируется в `armorHealthBonus` (server-only, не в NBT; после смерти
  новый `Player` чист, поэтому кэш ≠ сумма и бонус навешивается заново). Регенерация — плоский
  `addChakra` раз в 20 тиков (не трогает natural-regeneration cooldown, чтобы бонус нельзя было
  «выключить» тратой).
* **Меню J** (`client/gui/JutsuScreen`) — вместо старой команды `/jutsu list` список техник рисуется в
  GUI: строки берутся из `NarutoAbilities.COMBO_MAP` (combo → ability id, заполняется в
  `FMLCommonSetupEvent` на **клиенте тоже**, поэтому карта доступна без сервера), внутри группы
  сортируются по комбо.
  Клавиши рисуются **не** через `Component.keybind` (он зависит от раскладки ОС — на кириллице давал
  с/и/м), а из кода клавиши (`JutsuScreen#keyLetter` → латинские A–Z). Пагинация по 10 строк, кнопки
  `<`/`>` плюс прежние Become a ninja / Done. **Список показывается только когда игрок уже ниндзя**;
  иначе — подсказка `naruto.gui.jutsu.locked` и укороченное меню (кнопки подтягиваются вверх).
  **Группировка по типу**, а не по длине комбо: `JutsuScreen$Category` (BASICS/CLONES/DEFENCE/ELEMENTAL/
  SPACE/BODY/ILLUSION/**SHARINGAN/BYAKUGAN/DHARMA/TENSEIGAN/SENRIGAN/RINNEGAN**/OTHER) + карта `CATEGORIES` (id →
  категория; неизвестный id попадает в OTHER, а не пропадает), заголовки групп золотым. **Каждый глаз —
  своя группа**, а не одно общее «Додзюцу»: техники Шарингана, Бьякугана, Дхармы, Тенсейгана, Сенригана и
  Риннегана лежат со своим глазом, поэтому в меню видно, что к чему относится. Пагинация идёт по строкам
  (заголовок тоже строка), но страница **никогда не кончается на голом заголовке** (`buildPages` требует
  места под заголовок+технику), а группа, перешедшая на следующую страницу, **печатает заголовок
  заново** — иначе на новой странице шёл бы список имён без пояснения. Ширина панели считается по
  содержимому (`panelHalfWidth`) и никогда не уже ряда из трёх кнопок.
  **Ловушка фолбэка по ветке**: техника без явной записи в `CATEGORIES` попадает в категорию
  `BRANCHES.get(ветка её узла)`, а `SkillBranch.SAGE` там замаплен на `Category.BODY` («Усиление тела»).
  Поэтому всё из ветки мудреца без своего `Map.entry` уезжало в «Усиление тела» — так «Лечебная сеть
  Кацую» (`katsuyu_network`) и «Призыв железного стража» (`iron_guardian`) оказались не в «Режиме
  мудреца». Обоим добавлены явные записи `Category.SAGE` рядом с `senjutsu_charging`/`sage_mode`; для
  любой новой техники ветки `SAGE` без гейта по глазу/печати запись в `CATEGORIES` обязательна.
  **Помнит страницу и фильтр**: `rememberedPage` и `onlyUnlocked` — статические, поэтому закрытие меню,
  возврат из дерева скилов и повторное открытие продолжают с того же места и в том же режиме.
  **Кнопка `Unlocked Only`** (`onlyUnlockedButton`; зелёная надпись, когда фильтр включён, серая —
  когда выключен, плюс подсказка) фильтрует `entries` по `AbilityUnlocks.isUnlocked` в
  `rebuildPages`; при включении страница сбрасывается на первую. Список перестраивается, когда впервые приходят синхронизированные данные и
  при переключении фильтра, а не каждый тик. Кнопки ниндзя — один ряд
  `Skill Tree` · `Done` · `Unlocked Only` (`BUTTON_WIDTH = 96`, `BUTTON_GAP = 4`), над ним стрелки
  страниц; у не-ниндзя остаются `Become a ninja` / `I change my mind`.
  **Строки комбо-групп — одна на группу, по главной технике.** База группы (`3112` и т.п.) — одно комбо
  на три техники (клик / шифт / удержание), и в меню группа занимает **одну строку, названную клик-рукой**
  (у шарингановской `3112` — «Курай»); шифт- и удержание-руки перечислены только в тултипе строки
  (`naruto.gui.jutsu.hover.click/shift/hold`). Отдельными строками их выводить нельзя — это читалось как
  дубли одной техники. Чтобы выученная одна рука не пропадала вместе с невыученной клик-рукой,
  `isUnlocked(Entry)` считает строку открытой, если выучена **любая** рука группы (имя всё равно от  клик-руки).
  **Клик по строке больше не решается на клиенте.** Раньше `mouseClicked` сам отказывал, если его копия
  состояний «не изучено/отключено» говорила «нет», и это давало две болезни: (1) копия — только зеркало
  серверного набора, приходит с задержкой; (2) сравнение id там идёт по полному имени, а сервер сначала
  разворачивает namespace (`narutomod:x` ↔ `narutoaddon:x`), поэтому строка со «старым» id отказывала
  молча, хотя та же техника с клавиш кастовалась. Теперь левый клик **всегда** отправляет запрос
  (`activate`), а сервер проверяет всё заново и отвечает точной причиной (`notunlocked`, `techdisabled`,
  `jutsu.fail.shield`, режимы, цена, КД). Локально остаётся одно правило — «одноразовый каст по клику не
  запускается» (`!clickAnyTechnique && !controllable`), и оно теперь говорит `jutsu.fail.notcontrollable`
  вместо вранья про «не изучено». Серая строка (`isDisabled`) осталась только визуальной: сервер решает.
  **Список зависит от открытого глаза и обновляется на лету.** Ветка (группы и техники на своём комбо,
  у которых есть `ComboGroup.require`) видна только пока её глаз/режим включён: `requirementActive`
  в `buildEntries`. `tick()` сравнивает набор активных требований (`activeRequirementsOf`) с прошлым
  и при изменении пересобирает `entries`/`pages` и пересчитывает ширину колонки клавиш — поэтому
  включение глаза прямо из меню (клик по его строке) сразу показывает его техники, без перезахода.
  **Маркер «работает сейчас»** — зелёный `[+]` (`ACTIVE_MARKER`, `ACTIVE_COLOUR`) в **зарезервированной
  фиксированной колонке** слева от названия техники: берётся **только из синхронизированного состояния**
  (`toggleAbilityData` и т.п.), поэтому в меню видно, что `Chakra Fist`/`Chakra Regeneration`/`Kamui
  Phase`/`Water Walk` (и т.п.) прямо сейчас включены. **Жёлтый `[*]`** (`ARMED_MARKER`, `ARMED_COLOUR`,
  `armedAbilitiesOf`) — для техник, которые действуют, но **не жгут чакру каждый тик**: Чакра-щит
  (`shieldPoints > 0`), Второе дыхание (флаг `secondBreathArmed`, для этого он теперь едет на клиент через NBT-снимок serializeSyncNBT), Хенге
  (заполнен `hengeTarget`/`hengeEntityType`). Зелёный старше жёлтого: если техника и в тумблерах, и в
  «заряженных», рисуется зелёная. Ночное зрение — **исключение**: оно не помечается,
  потому что это тап-режим, а не «горящая» техника.
  **Клики по строке — только у «горящих» техник.** Меню остаётся справочником: клик предлагается
  ровно там, где технику можно включить/выключить, а не у любого каста. Право на клик даёт
  `Ability#isMenuControllable()` — по умолчанию это все `TOGGLE`-стойки, плюс переопределения у
  `ChakraShieldAbility` (мгновенный каст, но щит висит, пока его не пробьют) и `SageModeAbility`
  (вход и выход одним кастом, то есть стойка по смыслу). У мгновенных одиночных техник (Огненный шар
  и т.п.) и у каналов клика нет вовсе: ни подсветки строки, ни подсказки, ни пакета — случайный клик
  не выстрелит техникой. Единственное исключение — `/naruto menuclick` (см. раздел отладочных
  команд): флаг `menuClickAll` в данных игрока разрешает кликать **любую** изученную строку, потому
  что это выбор самого игрока, а не поведение по умолчанию.
  **ЛКМ** на такой строке включает/выключает стойку (`ServerAbilityActivatePacket`) или поднимает щит;
  **ПКМ** отключает технику или включает обратно: строка тускнеет, к имени добавляется
  `naruto.gui.jutsu.disabled_suffix` («(off)»), полоска освоения и маркеры пропадают, а ЛКМ по такой
  строке ничего не делает. Под курсором — подсказка с обоими действиями (`naruto.gui.jutsu.hint.*`),
  так что правый клик не надо угадывать. Клик берётся только по уже изученной и контролируемой строке.
  **Состояние отключённых** — `capabilities/disabledabilitydata/DisabledAbilityData` в `NinjaData`:
  `disabledAbilities` пишется в NBT (DISABLED_ABILITIES_TAG, входит в снимок serializeSyncNBT) и переживает перезаход; `@Sync`/трекер DisabledAbilityDataSyncTracker не работают,
  поэтому выбор переживает перезаход. Клиент только просит (`ServerToggleAbilityDisabledPacket`),
  решает сервер: он проверяет изученность и `isMenuControllable`, и если техника **работала** —
  корректно её останавливает (`removeAbilityEnded` для стойки, сброс `currentlyChanneledAbility` для
  канала), чтобы отключение не оставляло за серым рядком технику, жгущую чакру. Оба пакета каста
  (`ServerAbilityActivatePacket`, `ServerAbilityChannelPacket`) повторяют проверку
  `isAbilityDisabled` (она тоже смотрит `isMenuControllable`, так что старый сейв с «выключенным
  огненным шаром» ничего не блокирует) и отказывают `jutsu.fail.techdisabled`, так что хакнутый
  клиент это не обойдёт.

## Додзюцу (глаза)

Шесть глаз (Шаринган, Бьякуган 2.0, Риннеган, Сенриган, Тенсейган, Дхарма), все — **стойки** (`TOGGLE`) на общей базе `abilities/jutsus/AbstractDojutsuAbility`:
цена за тик через `masteryCost`, освоение по времени (`recordMasteryCredit`), список `EYES`, а
открытие любого глаза закрывает остальные (`closeOtherEyes`) и снимает их бонус (`clearEyeBonus`).
Клиентских рендеров глаз нет — синкается только состояние (`toggleAbilityData`). Свиток тира 3
обязателен только для самого глаза (`Skill.SCROLL_GATED` → `ability:sharingan/byakugan`);
ветка `JOUGAN` и `scroll_jougan` удалены в переработке Бьякугана;
активы покупаются узлами без свитка.

| Глаз / техника | Комбо | Тип | Цена | Файл |
| --- | --- | --- | --- | --- |
| Шаринган | `1223` (`C V V B`) | стойка | 0.35/тик | `SharinganAbility` |
| Аматэрасу | `12231` | INSTANT, КД 20 с | 150 | `AmaterasuAbility` + `AmaterasuEvents` |
| Бьякуган | `2322` (`V B V V`) | стойка | 0.4/тик | `ByakuganAbility` |
| Вращение небес | `23223` | INSTANT, КД 8 с | 30 | `RotationAbility` |
| Джоуган | — | **удалён** (заменён ветками byakugan/dharma_eye/tenseigan; три техники перенесены: `dimension_step`, `sewing_pocket`, `sewing_lock`) | — | — |
| Пространственный шаг | `32213` | INSTANT, КД 5 с | 40 | `DimensionStepAbility` (переписан в порталы «Врата») |
| Разрыв чакры | — | **удалено** (`ChakraSeverAbility`) | — | — |
| Кагуцути | `12232` | INSTANT, КД 6 с | 40 / 20 | `KagutsuchiAbility` |
| Сенриган | `3233` (`B V B B`) | стойка | 0.3/тик | `SenriganAbility` |
| Взор Сенригана | `32331` | INSTANT, без КД | 40 (возврат 0) | `SenriganSightAbility` |
| Полёт Сенригана | `32332` | стойка, нужен любой глаз | 0.3/тик | `SenriganFlightAbility` |
| Поглощение Момошики | `3232` (`B V B V`) | канал | 0.2/тик | `MomoshikiAbsorptionAbility` + `AbsorptionEvents` |

Переключение глаз — **атомарное**: на включении (`ServerAbilityActivatePacket`) пакет сам зовёт
`AbstractDojutsuAbility#switchFrom`, то есть старый глаз уходит из `toggleAbilityData` **до** того как
туда попадает новый. Раньше каждый upkeep закрывал «другой» глаз, и два глаза на один тик могли
взаимно погасить друг друга — Риннеган → Сенриган оставлял кастера без глаза вообще. `switchFrom` ещё
и зовёт `removeAbilityEnded` (бонус снимается, аура гаснет) в том же шаге.

* **Риннеган** сам даёт `+60` чакры и `+30` сенин-маны. **Вселенская сила** (`UniversalForceAbility`,
  тап — притяжение, шифт — отталкивание): притяжение бьёт лучом до `PULL_RANGE = 28`, импульс растёт
  от `PULL_BASE_SPEED = 0.75` до `PULL_MAX_SPEED = 2.2` с подъёмом `0.55` и наносит `6` урона
  (`indirectMagic`), отталкивание — радиус `12`, скорость `2.4`, подъём `0.9`, `4` урона своим
  (креатив, наблюдатели и `isAlliedTo` не задеваются). **Чибаку Тенсэй** — канал, и **тап больше не
  пшик**: `performServer` считает `held = max(0, ticksActive)` и всегда строит шар (минимальная сила
  `MIN_POWER = 0.2`), а от `0` до `FULL_CHARGE = 160` тиков сила растёт до 1.0. От силы зависят радиус
  шара (`MIN_RADIUS = 5` → `chibakuTenseiRadius`, по умолчанию 16, читается геттером, а не кэшем),
  высота подъёма (8 → 26 блоков), эллипсоид притяжения (2.1 радиуса по горизонтали, вертикально — до
  земли, поэтому шар не оставляет стоящих под собой) и урон падения (`20` → `55` в центре). Цена —
  `OPENING_COST = 40` в первом тике канала (и в тапе) плюс `CHAKRA_PER_TICK = 2.0` за каждый тик:
  полный заряд ≈ 360 чакры, тап — 42. Отдельного `RELEASE_COST` больше нет (иначе после честно
  оплаченного удержания шар мог не построиться из-за пустой полоски). Цель — земля под прицелом
  (`aimPoint`, до 48 блоков). Освоение — по тикам (`MASTERY_CREDIT_PER_TICK`), `recordMastery` пуст.
  Тайминг: `RISE_END = 140` (7 с), `HOLD_END = 410` (20,5 с), `IMPACT_AGE = 460` (23 с),
  `BURST_END = 490` (24,5 с, из них 1,5 с — рассыпание). **Ядро не
  двигается как сущность**: и его высота, и скорость подъёма — функция возраста (`ballCenterY`), её
  считают обе стороны, а рендер берёт клиентский сглаженный счётчик `renderAge` (прибавляется ровно 1
  за клиент-тик и подтягивается к синку только при расхождении). Двигать сущность нельзя: у обычного
  `Entity` `lerpTo` — это `setPos` без интерполяции, поэтому пакет позиции на тик давал ровно то
  дёрганье, из-за которого шар «шагал» в небо. По той же причине свет для блоков считается не в точке
  сущности (она на земле), а в точке шара (`LevelRenderer#getLightColor`).
  **Техника не трогает мир**: шар — это `ChibakuTenseiRenderer` (воксельная оболочка из ~1100
  блоков местного грунта на решётке радиуса 10; **палитра берётся из реальной земли вокруг** —
  сэмплируется 200 точек в радиусе 20, **половина — поверхностный слой** (трава/песок/снег), и каждый
  блок рисуется своим биомным тинтом через `BlockColors#getColor(..., level, pos, 0)` +
  `ModelBlockRenderer#renderModel` (тинт применяется только к quad'ам с `tintIndex`, поэтому у травяного
  блока зелёный верх и обычные земляные бока — в лесу шар травяной, в пустыне песчаный, в незере из
  незеррака), а не фиксированным «камень + земля»). Блоки в оболочке выбираются **с весом по частоте**
  (сколько такого блока реально лежит вокруг), а не поровну. **Каждый куб повёрнут на случайные кратные 90°**
  (`ORIENT_X/Y/Z`): иначе трава показывает зелёные торцы только на макушке шара, а с любого бока шар
  выглядит земляным — это и была жалоба «только камень и земля». Каждый блок **вырывается из земли** в
  кольце **1,6–3,4 радиуса** вокруг шара (в разы шире самого шара, поэтому собирает со всего поля
  воронкой) — стартовая точка
  всегда на реальной высоте рельефа под ней, из воздуха блоки не появляются), медленно дрейфует к своей
  ячейке **4,2–6,25 с** **по прямой линии** (без закрутки и кувыркания; оболочка до конца сборки не
  вращается, поэтому линия действительно прямая) и садится в неё; порядок
  запуска почти случайный (75 % разброс, 25 % уклон снизу вверх); задняя половина не рисуется; на
  `IMPACT_AGE` оболочка **рассыпается** — каждый блок летит наружу и падает, это `drawScatter`), а
  `ChibakuTenseiEntity` только
  двигает ядро, **тянет сущности в центр** и бьёт по площади. Притяжение — **маленький шаг телепортом
  строго к центру** (`PULL_MAX_STEP = 0.7` бл/тик, шаг тем меньше, чем ближе), поэтому моба ведёт
  плавно и по прямой, без борьбы с его ИИ и без «карусели» по оболочке. В центре работает `coreBlast`
  каждые `CORE_BLAST_INTERVAL = 4` тика: урон `1 + power` (по 2 на полном заряде) всем живым в радиусе
  `2 + 3·power`, взрыв-частица в сердце и вспышка на поверхности (внутри шар не видно), каждые два
  взрыва — `EXPLOSION_EMITTER` + звук `GENERIC_EXPLODE`. Это 5 взрывов в секунду и ~10 урона в секунду
  в ядре: железный голем (100 HP) умирает за ~10 с, не доживая до падения. `bite` перед каждым ударом
  обнуляет `invulnerableTime` (иначе ванильный кулдаун съедал бы 4 из 5 попаданий) и бьёт из позиции
  центра, а не из точки сущности — иначе отброс уводил бы жертву вбок. Никаких `FallingBlockEntity`,
  `setBlock`, `destroyBlock` или `level.explode` в ней нет, поэтому `ExplosionEvents` про Чибаку больше
  не знает. Урон — свой тип `narutomod:chibaku_tensei`, рендер живёт на синкаемых
  `DATA_AGE`/`DATA_RADIUS`/`DATA_START_Y`.
  **Грабли:** `Level#getHeight` на **клиенте** отдаёт `getMinBuildHeight()` для колонки, чанк которой
  ещё не загружен. Если считать по нему точки старта и палитру, блоки стартуют на y≈−64 (ползут
  из-под земли, «из ниоткуда») и палитра получается пустой → фолбэк «камень+земля». Поэтому в
  `ChibakuTenseiRenderer#surfaceY` такой ответ (и расхождение больше 80 блоков) подменяется
  синканным `ChibakuTenseiEntity#getStartY()`.
* **Шаринган** даёт панель цели (`client/gui/SharinganGUI`, читает `Minecraft#crosshairPickEntity`,
  24 блока, прямая видимость: имя, HP, броня, эффекты), подсвечивает мобов под гендзюцу и снимает
  `DARKNESS` с кастера каждый тик. **Предвидение удара** (`events/SharinganEvents`): пока глаз открыт,
  первый урон от другого тела (ближний или снаряд) режется на `75 %` (`BASE_DODGE`), при полном
  освоении — на `85 %` (`+10 %` от `Mastery.level`); после срабатывания кулдаун `READ_COOLDOWN = 100`
  тиков в `narutomod:sharingan_read_until` (`persistentData`, переживает перезаход). Не срабатывает
  на свой урон, `BYPASSES_INVULNERABILITY` и креатив/наблюдателя. **Аматэрасу** — свой тип урона `narutomod:amaterasu` (JSON в
  `data/narutomod/damage_type/`), 10 с горения, 6 сразу + 3/с, водой и огнестойкостью не тушится:
  таймер живёт в `getPersistentData()` (`narutomod:amaterasu_until` / `_caster`), урон идёт из
  `AmaterasuEvents#onLivingTick`. Цена — **150 чакры** (почти полная полоска): один каст это решение,
  а не ротация. **Печки:** в момент поджога `AmaterasuEvents#heatFurnaces` обходит все
  `AbstractFurnaceBlockEntity` в радиусе 8 блоков от жертвы и кладёт их позиции в
  `FURNACE_BOOSTS` (per-dimension `BlockPos → gameTime окончания`), а `AmaterasuEvents#onLevelTick`
  30 секунд двигает им `cookingProgress` на `FURNACE_COOK_BOOST = 9` за тик (ваниль добавляет свой
  один — итого **×10**) и держит `litTime ≥ 40`. Позиции, а не block entity: чанк может выгрузиться
  и вернуться внутри этих 30 секунд. **Кагуцути** — вторая половина того же огня, 40 чакры за тап и 20
  за шифт, оба прочтения требуют, чтобы в радиусе 12 блоков уже горел чёрный огонь (иначе
  `jutsu.fail.kagutsuchi.noflame`, каст бесплатен). **Тап расхлёстывает огонь**: `spreadTargets` берёт
  всех живых в радиусе 12, кроме самого кастера, союзников и друзей (`Friends.isOwnSide`, он же
  закрывает прирученных питомцев), креатива и уже горящих, и поджигает каждого через
  `AmaterasuEvents#ignite` (полный огонь: 6 урона сразу и своя длительность). Если передавать огонь
  некому — `jutsu.fail.kagutsuchi.nobody`. **Шифт гасит**: `AmaterasuEvents#snuffAround` снимает все
  чёрные огни в радиусе 12, чужие и свои — так тушат друга, поймавшего чужую Аматэрасу, и случайно
  подожжённое животное. Сбора огней на одну цель больше нет: `gather`, `looseFlames`,
  `Targeting.lookedAtEntity`, `TICKS_PER_FLAME` и `DAMAGE_PER_FLAME` удалены вместе с ним.
* **Бьякуган** переиспользует сенсорику: `ClientSensingData#tick` при открытом глазе ставит радиус
  `ByakuganAbility#visionRadius(ninjaData)` — база `VISION_RADIUS = 16` плюс узлы `BYAKUGAN_RANGE`
  (`byakugan_wide`, `byakugan_wide2` по `+8`, итого 32) — и **полную** интенсивность каждому телу,
  поэтому `SensingEspRenderer` рисует силуэты сквозь стены без ступеней освоения. **Мягкий кулак**
  (`events/ByakuganEvents`): каждый удар рукой при открытом глазе снимает у игрока `10` чакры и
  ставит `narutomod:tenketsu_until` на `60` тиков — запечатанный **не может начать** технику (оба
  пакета каста проверяют `ByakuganEvents#isSealed`, но снять уже работающую стойку можно, иначе
  кастер застрял бы с оплатой за тик), моб получает Weakness + Mining Fatigue на `100` тиков.
  Друзья/союзники не задеваются. **Вращение** в 5 блоках отбрасывает живых (кроме своих/креатива),
  даёт Resistance II и `invulnerableTime = 20`, а чужие `AbstractArrow`/`AbstractHurtingProjectile`
  **отражает обратно** (скорость не ниже `1.35`, своя — `×1.1`, владелец меняется на кастера, чтобы
  отражённое ранило стрелявшего); прочие снаряды по-прежнему уничтожаются.
* **Поддержание глаза дешевеет с освоением.** Общий путь цены — `AbstractDojutsuAbility#upkeepCost`,
  через который и проверка, и оплата: `ByakuganAbility` поверх обычного `masteryCost` умножает цену на
  `Mth.lerp(освоение, 1.0, UPKEEP_AT_FULL_MASTERY = 0.1)` — на полном освоении остаётся десятая часть
  (с учётом конфиговой скидки 40% это ≈`0.024` чакры/тик против базовых `0.4`). Вторым хуком
  `upkeepInterruptsRegen(cost)` глаз при дешёвом поддержании **не глушит собственную регенерацию** чакры
  (сравнение с `NarutoConfig.chakraRegen`): иначе `useChakra(..., 20)` каждый тик держал бы реген-кулдаун
  вечно и «почти бесплатно» оставалось бы убыточным. Другие глаза ведут себя как раньше.
* **Урон ветки Бьякугана растёт с освоением** — `ByakuganAbility#masteredDamage(ninjaData, ability, base)`:
  `base × (1 + MASTERY_DAMAGE_BONUS × Mastery.level)`, где `MASTERY_DAMAGE_BONUS = 0.75f` (то есть
  +75% на полном освоении). Через него идут все уронные техники ветки: «Воздушная ладонь» (`4 → 7`),
  «Копьё ладони» (`12 → 21`), «Небесное вращение» (`2 → 3.5` за удар раз в 5 тиков), «Очищение
  джукена» (`6 → 10.5`) и «Шестьдесят четыре ладони» (`1.5 → 2.625` за ладонь; вес ладони считается
  один раз при выпуске ката и едет в `PendingStrike.damage`, чтобы удары в полёте не меняли цену).
  Удар рукой и волна Мягкого кулака получают тот же множитель **один раз** — в `LivingHurtEvent`
  (`JukenEvents`), рядом с анатомическим ×5 по числу убийств этого типа моба; поэтому множитель не
  продублирован в базовом уроне волны. Освоение читается **через реестровый ключ**
  (`Mastery.level(ninjaData, ability)`), а не по константе `ID`: у части этих техник `ID` до сих пор
  в легаси-неймспейсе `narutomod`, а касты пишутся под `narutoaddon`.
* **Число ладоней «Шестидесяти четырёх ладоней» ограничено освоением** —
  `SixtyFourPalmsAbility#maxPalms`: пороги `0 / 0.10 / 0.25 / 0.45 / 0.65 / 0.85` дают
  `2 / 4 / 8 / 16 / 32 / 64` ладони (`PALM_MASTERY`/`PALM_COUNTS`), при выключенном
  `NarutoConfig.masteryEnabled` — сразу 64. Предел задаёт и длину удержания (`maxHoldTicks` →
  `PALM_TICKS`): на следующем после порога тике `handleCost` возвращает false, канал сам
  заканчивается и ката бьёт ровно освоенное число раз; `performServer` дополнительно клампит
  `hits` через `Math.min` на случай STOP-пакета. Освоение набирается «по работе»
  (`recordMasteryCredit`, 1/300 каста за тик), поэтому первые касты дают 2 ладони, а полные 64
  приходят только к концу кривой. `hideChannelMessages` глушит штатные «начал/перестал
  удерживать» (иначе автопрекращение на пределе врало бы), свой старт печатается один раз, а
  каждый порог — сообщением `jutsu.sixty_four_palms.charge` в action bar. Зарядка и выбор цели
  разделены: канал можно вести по воздуху, а цель берётся `Targeting.lookedAtEntity` в момент
  отпускания (нет цели — `jutsu.fail.sixty_four_palms.notarget`, без КД).
* **Джоуган** — **удалён** (класс `JouganAbility` и `events/JouganEvents` удалены; три техники перенесены:
  `dimension_step` переписан в порталы «Врата», `sewing_pocket`, `sewing_lock`). См. раздел
  «Бьякуган 2.0, Дхарма и Тенсейган».
  **Пространственный шаг** ищет точку с **дальнего конца** луча назад (иначе шаг упирался бы в
  ближнюю сторону стены), проверяет `level.noCollision` на AABB игрока и телепортирует, сбрасывая
  `fallDistance`; нет места — `jutsu.fail.dimension_step.nospace` и каст бесплатен. **Разрыв чакры**
  снимает все полезные `MobEffectInstance`, вешает Weakness II / Slowness II / Glowing на 5 с и у
  игрока списывает до 80 чакры через `NinjaCapabilityHandler.NINJA_DATA`.
* **Сенриган** — самый дешёвый глаз: сам по себе не даёт ни чакры, ни брони, ни урона, только
  тонкое золотое кольцо частиц над головой, а его смысл — **чужое тело и полёт**.
  **Взор Сенригана** (`32331`) — это **вселение**, а не обзор: `Targeting.lookedAtEntity` ищет
  своего `ShadowCloneEntity` (радиус 128, только загруженные чанки). Под `narutomod:senriganHome`
  в `player.getPersistentData()` пишется **вся оставленная оболочка** — координаты/измерение,
  здоровье, yaw/pitch, `Inventory#save` (слоты и выбранный), активные `MobEffectInstance` — и только
  потом кастер переезжает телом клона: `#takeBody` очищает инвентарь, кладёт в него оружие клона
  (главная рука), его стрелы (второй слот хотбара), его броню и вторую руку, ставит
  `setHealth(clone.getHealth())` (обычно 1 HP — клон боевой) и копирует эффекты клона. Вместе с телом
  переезжают и **не-эффекты**: `remainingFireTicks`, `ticksFrozen`, `airSupply` — своё горение/обморожение/запас
  воздуха остаются в оставленной оболочке (`HOME_FIRE`/`HOME_FROZEN`/`HOME_AIR` в том же теге), а
  надевается то, что было у клона. Иначе огонь «переезжал» вместе с игроком, потому что это поля
  сущности, а не `MobEffectInstance`. Клон `dispel()`-ится. То есть вселение — это буквально «надеть»
  клона: его инвентарь, его здоровье, его баффы и дебаффы. **Тело клона не лечится:** пока идёт
  вселение, `events/SenriganEvents#onLivingHeal` гасит `LivingHealEvent` (голодная регенерация,
  насыщение и эффект Regeneration), поэтому 1 HP так и остаётся одним HP — вселение это короткий
  вылаз, а не бесплатная заправка до полного здоровья. Обратный каст **бесплатный** (работает, даже
  если глаз закрылся или чакра
  кончилась — застрять в клоне нельзя) и зовёт `#endPossession`: `#restoreBody` возвращает
  сохранённый инвентарь, эффекты, огонь/обморожение/воздух, а **всё подобранное за время вселения**
  (слоты 2–35, броня и вторая рука клона не в счёт) переносится домой через `Inventory#add`, не
  влезшее падает под ноги.
  Снаряжение клона при этом выбрасывается — это была копия. Таймера нет: вселение держится, пока
  его не снимут. Смертельный удар не убивает — `events/SenriganEvents#onLivingHurt` отменяет его и
  зовёт `endPossession` (здоровье возвращается к сохранённому), а урон с
  `BYPASSES_INVULNERABILITY` (пустота, `/kill`) не перехватывается. Смерть и клонирование зовут
  `SenriganSightAbility#clear`, который **сначала возвращает тело** (инвентарь и эффекты), а уже
  потом ваниль роняет лут — иначе на земле оказались бы копии клона, а настоящие вещи застряли бы в
  теге.
  **Полёт Сенригана** (`32332`, `SenriganFlightAbility`, TOGGLE 0.3 чакры/тик) — отдельная техника:
  нужен **любой** открытый глаз (`AbstractDojutsuAbility#anyEyeActive`), `mayfly`/`flying`
  запоминаются в `narutomod:senriganFlight` и возвращаются `release` (вызывается из
  `handleAbilityEnded`, `PlayerEvents` на смерть и `NinjaCapabilityHandler#playerClone`), поэтому
  креатив сохраняет крылья, а выживание их не получает. Освоение — по времени удержания.
  Конфиг — `dojutsu.senriganEnabled`.
  **Новый набор Сенригана (пассивки работают только при открытом глазе, `ToggleState.isActive(ninjaData, "senrigan")`).** Пассивки: отмена судьбы (`events/SenriganFateEvents` — раз в 30 минут смертельный удар отменяется), симпатия торговцев (`events/SenriganTradeEvents` — скидка на офферы), взгляд удачи (`events/SenriganLuckEvents` + `mixin/common/SenriganFortuneMixin` — Fortune III и Looting III), зрение ловушек (`events/SenriganTrapEvents` — подсветка ловушек/растяжек). Техники: **Импульс глубины** `senrigan_pulse` (`31323`, INSTANT, `abilities/jutsus/SenriganPulseAbility` — переиспользует `ClientboundRevealPacket`/`ClientRevealData`/`ClientRevealRenderer`, KIND_MECHANISM), **Взгляд странника** `senrigan_freecam` (`31313`, TOGGLE, `SenriganFreecamAbility` + `mixin/client/FreecamCameraMixin`), **Метка судьбы** `senrigan_deathmark` (`311321`, TOGGLE, `SenriganDeathmarkAbility` + `events/SenriganDeathstepEvents` — при смерти с открытым глазом ставит бревно-метку), **Шаг судьбы** `senrigan_deathstep` (`31321`, INSTANT с КД, `SenriganDeathstepAbility` — перенос к метке, гейт `ability:chakra_marker`), **Власть над Миром** `senrigan_world` (`31333`, INSTANT, `SenriganWorldDominionAbility` + `events/SenriganWorldDominionEvents` + `client/gui/WorldDominionScreen`, пакеты `ServerWorldDominionPacket`/`ClientboundWorldDominionPacket`; время 300 чакры, погода 500). HUD «Анализ угрозы» — `client/SenriganThreatOverlay`. Новые свитки — `SCROLL_SENRIGAN_PULSE/FREECAM/DEATHMARK/DEATHSTEP/WORLD`, лут — `data/narutoaddon/loot_modifiers/scrolls_tier2.json`. Строки — `naruto.skill.senrigan_*` и `jutsu.senrigan.*` в обоих lang-файлах.
  **Доработки Сенригана (после 05.11.2026).** HUD «Анализ угрозы» больше не берёт надетую экипировку:
  `events/SenriganThreatEvents` раз в 20 тиков прокатывает **loot-таблицу** моба 8 раз детерминированным
  seed (`entity.getId() * 341873128712L + 132897987541L + i`), в превью попадают предметы с частотой ≥ 4/8
  с максимальным количеством (максимум 4 слота), кэш — по `entity.getId()`, чистится при выходе из радиуса.
  Результат уходит пакетом `network/s2c/ClientboundThreatDropsPacket` → `client/ClientThreatDrops`;
  `client/SenriganThreatOverlay` рисует билборд **над головой моба** в мировых координатах (образец —
  `ByakuganReadOverlay`, но **без** `ByakuganPostEffect`) и пропускает карточку, если
  `mc.level.clip(ClipContext.Block.COLLIDER)` упёрся в блок раньше моба. Комбо «Уклонения» — `324`.
  **Freecam** (`senrigan_freecam`): на время режима клиент выставляет `CameraType.THIRD_PERSON_BACK`
  (в третьем лице `Camera#isDetached()` истинно, и модель игрока не скрывается), серверный
  `events/SenriganFreecamEvents` держит якорь (`Map<UUID, Vec3>`, обнуление `deltaMovement`, телепорт при
  уходе > 1 блока) и отменяет `LivingAttackEvent` (кроме `outOfWorld`/`genericKill`); клиент обнуляет
  `input.forwardImpulse/leftImpulse/jumping`, а камера берёт `ClientSenriganFreecam.interpolatedOffset(partialTick)`
  (`Mth.lerp` между `prevOffset` и `offset`) — иначе полёт дёргается. **Власть над Миром**: в
  `WorldDominionScreen` время — `AbstractSliderButton` (0..23999, шаг 1000, подпись ЧЧ:ММ + фаза суток),
  погода — три кнопки; `ServerWorldDominionPacket` несёт `int value`; сервер не ставит время сразу, а
  ведёт `TIME_SHIFT` — 100 тиков, дельта вперёд по модулю 24000, и **рассылает
  `ClientboundSetTimePacket` каждый тик** (ванильная синхронизация раз в секунду дала бы ступеньки).
  **Шаг судьбы** перед поиском метки синхронно грузит её чанк (`getChunk(chunkX, chunkZ)`), удаляет маркер
  helper-ом `discardOwnedMarkers` (радиус 2 до телепорта, 4 после) — без загрузки чанка сущность не
  находилась и бревно оставалось. **Пульс** дополнительно показывает руду: тег `forge:ores` + свои
  `KIND_ORE_*` (4–14) в `ClientboundRevealPacket`, цвет на каждый тип в `ClientRevealRenderer#colourOf`,
  лимит маркеров 512 → 1024; структуры ищутся только в **уже загруженных** чанках 5×5
  (`getChunkSource().getChunkNow` + `getAllStarts`), максимум 5, пишутся в чат
  (`jutsu.senrigan.pulse.structures`), имена — `naruto.structure.<path>` с fallback на path.
  Тенсейган: «Удар метеорита» не срабатывал при приземлении из полёта — `Player#travel` при
  `abilities.flying` каждый тик зовёт `resetFallDistance()`, а `LivingFallEvent` при `fallDistance == 0`
  не приходит вовсе; теперь `events/TenseiganPassiveEvents` трекает `AIRBORNE_PEAK` и бьёт по
  `METEOR_MIN_DROP = 15.0`.
* **Поглощение Момошики** (`3232`, **канал** 0.2 чакры/тик, `canActivateBelowMinCharge() → false`,
  ветка `RINNEGAN`, узел `eye_absorb` за пассивкой `eye_palm`) — ладонное око: чужая техника не
  блокируется, а **съедается**. Ладонь именно **удерживается**: тап ничего не делает, а отпускание
  клавиш закрывает её. Ловля висит на `ProjectileImpactEvent` (`events/AbsorptionEvents`): если
  `EntityHitResult` попал в игрока с открытой ладонью, событие отменяется, снаряд `discard()`-ится и
  его стихия падает в `capabilities/absorption/AbsorptionData` (per-nature счётчики, кап
  `MAX_PER_NATURE = 3`). Отмена здесь работает потому, что Forge зовёт `onProjectileImpact` **до**
  `onHit` и в `AbstractHurtingProjectile`, и в `ThrowableProjectile` (проверено по патчам). Стихии
  только три — `FIRE` (огненный шар), `WATER` (водяная пуля), `WIND` (расенсюрикен): других
  бросаемых стихий в моде нет. Отдача — на `LivingHurtEvent` (`HIGH`): если урон нанесён **самим
  кастером** и его тип урона той же стихии (`fireball`/`fire_breath`/`amaterasu`, `water_bullet`,
  `wind_release`), то `AbsorptionData#take` списывает **все** заряды сразу и урон множится на
  `1 + 0.5 × заряды`. `isActive` читает `getCurrentlyChanneledAbility()`, а `performServer`
  (STOP-путь канала) зовёт `AbsorptionData#clear`; смерть и выход из игры тоже их теряют (в NBT не
  пишутся). HUD — `client/gui/AbsorptionGUI` (точки над полосками: оранжевые огонь, синие вода,
  зелёные ветер, появляются только когда есть что показывать). Своей опции в конфиге нет — наследует
  `rinneganEnabled`.
* **Конфиг:** `dojutsu.sharinganEnabled`, `dojutsu.byakuganEnabled`,
  `dojutsu.senriganEnabled`, `dojutsu.dharmaEyeEnabled`, `dojutsu.tenseiganEnabled`
  (рядом с `rinneganEnabled` / `chibakuTenseiEnabled`). `dojutsu.jouganEnabled` удалён.
  Выключенный глаз отказывает и своим активам.
* **Дерево:** ветки `SHARINGAN` (11 узлов: глаз, Аматэрасу и Кагуцути за подводками), `BYAKUGAN` (11 узлов:
  глаз, Вращение и два узла `BYAKUGAN_RANGE`),
  `SENRIGAN` (8 узлов) и `RINNEGAN` (11 узлов, включая поглощение), а также новые `DHARMA` и `TENSEIGAN`
  (по 12 техник + пассивки) — каждая своя доска с центром-пассивкой; техника всегда висит на пассивке-подводке,
  а не на другой технике. Ветка `JOUGAN` удалена.
* **Свитки:** `scroll_sharingan` / `scroll_byakugan` в `NarutoItems`,
  креатив-табе материалов, `loot_modifiers/scrolls_tier3.json` (вес 1, те же сундуки, что у
  Риннегана). `scroll_jougan` удалён.

## Друзья (`friends`)

Двусторонний договор между игроками: техники мода не задевают друга, а клоны кастера считают друзей
своими. Хранится **в мире**, а не в данных игрока.

| Что | Где |
| --- | --- |
| Хранилище | `friends/FriendsSavedData.java` — `SavedData` (`narutomod_friends`), дружбы, запросы с метками времени, запомненные имена |
| Единая точка правды | `friends/Friends.java` — `playerId`, `areFriends`, `isOwnSide`, `isTechniqueDamage`, `onLogin`, `sendState`, `notify` |
| Действия | `network/c2s/ServerFriendActionPacket.java` — REQUEST / ACCEPT / DECLINE / REMOVE / CANCEL, вся проверка на сервере |
| Синк и уведомления | `ClientboundFriendsPacket` (три списка), `ClientboundFriendNoticePacket` (запрос/ответ) |
| Клиент | `client/ClientFriendsData.java`, `client/gui/FriendsScreen.java` (кнопка «Друзья» внизу справа в `SkillTreeScreen`) |
| События | `events/FriendEvents.java` — `PlayerLoggedInEvent` + страховка `LivingHurtEvent` |

* **Данные в мире, а не в игроке.** `FriendsSavedData` лежит в `server.overworld().getDataStorage()`,
  поэтому удаление из друзей доходит до офлайн-игрока, а запрос, отправленный офлайн, ждёт его входа.
  `Friends.data(Level)` на клиенте всегда `null` — там `areFriends` честно возвращает `false`.
* **Кто «свой».** `Friends#playerId` — это сам игрок для `Player` и владелец для `ShadowCloneEntity`;
  у мобов, стрел и мира id нет, поэтому дружба их не касается. `isOwnSide(source, candidate)` =
  «тот же», `isAlliedTo`, или друг — им фильтруют взрывы и площадные техники.
* **Клоны.** `ShadowCloneEntity#isAlliedTo` считает друзей владельца союзниками (и клонов их клонов),
  `setTarget` отказывает другу даже в самозащите, а `CloneOwnerHurtTargetGoal` /
  `CloneOwnerHurtByTargetGoal` / `CloneDefendOwnerGoal` пропускают друга отдельной проверкой.
* **Техники.** Точечные цели (`ChakraSever`, `UniversalForce`, `Rotation`, `ChakraThread`, `Amaterasu`,
  `Kamui`) спрашивают `Friends.areFriends` в своих `isValidTarget`/`canAffect`; площадные
  (`BreathCone`, `Rasengan`, `Kirin`, `ChibakuTenseiEntity`, `RasenshurikenJutsuEntity`) — в фильтре
  целей (Кирин — через `isOwnSide`, см. ниже); взрывы — `ExplosionEvents` через `isOwnSide`. Страховка `FriendEvents#onLivingHurt` отменяет
  урон клона по другу и урон техники мода между друзьями, но **не** обычный удар игрока.
* **Кирин бил по своим и не давал опыта.** Две отдельные ошибки в `KirinAbility`:
  фильтр целей звал `caster.isAlliedTo(target)` — проверка идёт **от игрока к цели**, поэтому клон
  (`ShadowCloneEntity#isAlliedTo` переопределён только в сторону владельца) и питомец под неё не
  попадали; теперь `Friends.isOwnSide(caster, target)`, как во всех площадных техниках. Второе: урон
  шёл `damageSources().lightningBolt()` **без атакующего**, а ванильный опыт капает только с игрока в
  kill credit (`KillCreditEvents` закрывает лишь клонов/марионеток) — отсюда ноль опыта и чужая
  смерть. Заведён свой тип `NarutoDamageTypes.KIRIN` (`data/narutoaddon/damage_type/kirin.json`,
  `message_id = narutomod.kirin`, строки `death.attack.narutomod.kirin[.player]`), урон несёт кастера,
  и он же остаётся в кредите на болт, который добивает цель в следующие пару тиков. Плюс сам ванильный
  болт бьёт всё в радиусе 3 блоков (кастер и клоны рядом с целью), поэтому при своём в этой зоне болт
  спавнится `setVisualOnly(true)` — без урона и поджога, цель всё равно получает урон техники.
* **Правило опыта за технику.** Ванильный XP за убийство выдаётся только пока у жертвы живёт
  `lastHurtByPlayerTime` (устанавливается на 100 тиков ударом, чей `DamageSource` несёт игрока;
  `LivingEntity#die` → `dropExperience`). Поэтому урон «магией без атакующего»
  (`caster.damageSources().magic()`, `lightningBolt()`, `drown()`) убийство не засчитывает: нет ни
  опыта, ни достижений, ни kill credit. `KillCreditEvents` спасает только случай, когда кредит есть и
  это клон/марионетка. Тот же 100-тиковый запас кредита означает, что «добивочный» урон в том же
  ударе (стена врат, плащ, стихийная кромка, вторая половина павлина) кредит уже имеет; для надёжности
  `KillCredit.credit` теперь стоит и прямо перед этими ударами.
  Для одиночных источников, которые бьют сами по себе, есть `util/KillCredit#credit(caster, victim)` —
  ставит `setLastHurtByPlayer` перед `hurt` и **не меняет тип урона** (теги, сообщения о смерти и все
  хуки, которые узнают тип, остаются как были). Проставлено: хвост чакра-плаща, кнут хвостатого,
  руки совершенного плаща, свип треснувшей печати, костяные пули, Цукуёми, аура Инь-Ян, водяное
  дыхание (drown), Киба (доп. цели + `isOwnSide` в фильтре — там была та же односторонняя проверка,
  что в Кирине), Кабуто-вари, удар лимба, взрыв тренировочных грузов, ответный разряд молнии,
  кровавый ритуал Хидана.
  **Кровотечения и нить Нуибари** бьют анонимной магией уже после удара, поэтому владелец пишется на
  жертву в момент наложения: `CamelliaDanceAbility.BLEED_BY_TAG` (ставят `ClanTechniqueEvents`,
  `BleedingBladeAbility`, `TravellingArcEntity`) и `NuibariItem.THREAD_BY_TAG` (ставит `NuibariItem`).
  В тике (`KenjutsuTaijutsuEvents#onLivingTick`, `NuibariEvents#onLivingTick`) владелец читается и
  кредитуется перед `hurt`, а тег снимается вместе с меткой. Раньше 60–100 тиков кровотечения
  доживали до конца кредита (`lastHurtByPlayerTime` тикает вниз), и добивающий тик опыта не давал.
  Осталась только «чужая» магия без владельца: `GravityWell` без кастера (колодец пережил выход из
  игры) и `DharmaCubeEntity` без владельца — кредитовать некого.
* **Запросы не истекают** и разрешают имя сначала среди онлайн-игроков, потом через
  `MinecraftServer#getProfileCache`. Имени, которого сервер не видел, ответить нечем —
  `naruto.friends.fail.unknown`. Запрос игроку, который уже запросил тебя, сразу становится дружбой.
* **UI.** `FriendsScreen` — одна прокручиваемая страница с тремя списками; действия нарисованы
  кликабельными словами (`Hit`), потому что строки скроллятся, а виджеты — нет. Экран ничего не
  решает: клик — это только пакет, а список перерисовывается из `ClientFriendsData` после ответа
  сервера. Входящий запрос показывает `SystemToast` + строка в чате, чтобы его было видно с закрытым
  меню.
* **Конфиг:** `[server.friends] friendsEnabled` (по умолчанию `true`). Выключение прячет механику, но
  записи не стирает.

## Восстановление чакры и стамины

Пассивный приток считается в `NinjaData#updateDataServer` раз в тик: `NarutoConfig.chakraRegen` /
`staminaRegen` плюс бонус дерева (`SkillEffect.CHAKRA_REGEN` / `STAMINA_REGEN`, величина «в секунду»
делится на 20), с задержкой после траты (`useChakra(cost, delay)`) и множителем
`CHAKRA_FLOW_MULTIPLIER = 4` под эффектом `chakra_flow`. **Креатив не заливает полоски**: автозаполнение
из `NinjaCapabilityHandler` убрано, вместо него `CREATIVE_REGEN_MULTIPLIER = 10.0f` — пул всё равно
тратится на каст, но возвращается в десять раз быстрее. Так в креативе видно реальную цену техники, а
не бесконечная полоска; тест на десяток кастов подряд всё равно возможен.

## Освоение техник (mastery)

Непрерывная прогрессия: каждая техника запоминает, **сколько раз её кастнули**, и от этого числа
растёт её освоение. Уровни не дискретны — каждый каст даёт немного.

* Кривая `m = casts^e / (casts^e + K^e)`, `K = NarutoConfig.masteryHalfwayCasts` (40 → половина за
  ~40 кастов), `e = NarutoConfig.masteryExponent` (по умолчанию 2 — начало освоения почти не
  двигается: пара кастов даёт доли процента, а не 7%; при `e = 1` кривая снова линейна). `m` всегда
  < 1. Все эффекты линейны от `m`.
* Хранится как **счётчик кастов**, а не уровень (`capabilities/mastery/MasteryData`,
  `Map<ResourceLocation,Integer>`), чтобы перетюнить кривую, не трогая сейвы. В NBT (`NinjaData`,
  `MASTERY_TAG`, входит в снимок serializeSyncNBT; `@Sync`/трекер MasteryDataSyncTracker не работает (для полоски в меню).
* Ядро — `abilities/mastery/Mastery.java`: `level(...)`, `cost(...)`, `reduceCooldown(...)`,
  `sealFree(...)`, `meditationRadius(...)`, `applyDeathPenalty(...)`.
* **Скорость прокачки для тестов**: `Mastery#gainMultiplier` (static, по умолчанию 1) множит **все**
  будущие начисления в общем `award(...)`, через который идут и `recordCast`, и `recordCredit`, — то
  есть замедляются/ускоряются одинаково техники «по кастам» и «по работе». Ставится командой
  `/naruto debug masteryspeed <x>` (0 замораживает, `reset` = 1), на уже накопленное не влияет и в
  NBT не пишется: перезапуск возвращает 1.
* **Учёт кастов** — один helper `Ability#recordMastery`, зовётся ровно в трёх точках успешного каста:
  instant-пакет (`ServerAbilityActivatePacket`), **включение** TOGGLE (там же; выключение не считается),
  и завершение CHANNELED (`ServerAbilityChannelPacket`: `STOP` при `ticks > 0` и `MIN_ACTIVATE`).
  По тикам счётчик **не** крутится. В креативе касты не считаются (`Mastery.recordCast`).
* **Освоение «по работе», а не по кастам**: техники-каналы, которые что-то накапливают, мастерятся
  тем, сколько они реально накопили, а не тем, как часто нажали клавишу (иначе `Chakra Charge` качался
  тапом `C`). Механизм — `Mastery.recordCredit(player, ninjaData, ability, credit)`: `credit` в
  «каст-эквивалентах», дробная часть копится в `MasteryData#credit` (`Map<ResourceLocation,Float>`,
  server-only, **не** в NBT и **не** синкается), а целые единицы падают в обычный счётчик кастов, так
  что полоска в меню и все эффекты работают как раньше. Техника зовёт `Ability#recordMasteryCredit(...)`
  из `handleChannelling`, меряя **фактическое** приращение (читать до/после `addChakra`, а не прибавлять
  номинал — в полную полосу чакра не влезает и работать не должна), и **переопределяет
  `recordMastery` в пустоту** — иначе завершение канала добавило бы ещё один каст.
  Единица кредита = **один полный столб**: `Chakra Charge` — `restored / getMaxChakra()`,
  `SenjutsuCharging` — `gathered / getMaxSeninMana()`.
* **Поддержание мастерят по времени, а не по кастам** (`MASTERY_CREDIT_PER_TICK = 1/(15*20)`, то есть один
  «каст» за пятнадцать секунд работы) — для TOGGLE и для тех каналов, чей смысл в длительности: `Chakra
  Regeneration`, `Kamui Phase`, `Water Walk`, Режим Мудреца (из `maintain`), Огненное
  Дыхание. Иначе техника, которую один раз включил, прокачивалась одним нажатием, а не работой. Эти
  техники зовут `recordMasteryCredit` каждый тик, а завершение тумблера/канала — по-прежнему
  **не** добавляет каст. **Исключение — `Chakra Fist`:** у него время простоя почти ничего не даёт
  (`IDLE_MASTERY_CREDIT_PER_TICK`, один каст за полчаса), а платят блоки и удары (см. раздел про
  кулак чакры).
* **Заряд чакры расширяет запас**: `ChakraChargeAbility#masteryChakraBonus` даёт
  `MASTERY_CHAKRA_BONUS = 25` × `m`, а `NinjaData#getMaxChakra()` прибавляет это рядом с бонусами
  медитации, брони, глаза и дерева. Это не стойка и не бафф: освоение лежит в NBT игрока, поэтому
  прибавка к максимуму остаётся навсегда, а все клампы и полоска HUD читают тот же геттер. Id
  техники продублирован в `ChakraChargeAbility#ABILITY_ID` (`narutomod:chakra_charge`), чтобы
  геттер не дёргал реестр способностей (иначе получался цикл инициализации через `NarutoAbilities`).
* **Скидки**: `Ability#masteryCost(ninjaData, base)` — цена через него и в проверке, и в списании;
  снижение КД — централизованно в `Ability.Cooldown#registerCooldown` (по строковому id техники).
  Оба вклада — `masteryCostReduction` / `masteryCooldownReduction` (по 0.4). Исключения — «весь столб»
  (`ChakraShield`, `SecondBreath`): у них бонус качественный (щит: скорость конверсии чакры в
  очки `0.15 → 1.0` по `m`; Darkness `1200→600`).
  `registerCooldown` теперь принимает `player` (нужен presence-gate клонов).
* **Мультиклон**: клонов `lerp(minClones, masteryMaxClones, m)` (+1 разброс) — `4 → 10`
  (`Settings#masteryMaxClones`; у остальных техник = `maxClones`, то есть без роста).
* **Печать**: `Settings#requiresSeal` — только мультиклон и медитация. При `m >= masterySealFree` (0.9)
  печать **не нужна нигде** (`Mastery.sealFree`), проверка в `handleCost`, списание в `performServer`.
* **Боевые клоны — presence-gate по своей технике, а не общий таймер**: `ShadowCloneEntity` хранит
  `sourceAbility` (id техники, NBT `SourceAbility`), и `ShadowCloneJutsuAbility#checkCooldown` ищет
  живых клонов **этого же** источника. Теневой клон больше не блокирует мультиклона, чиби или
  сюрикен, но второй теневой клон ждёт, пока уйдёт первый. Рабочие (`isWorker()`) считаются
  отдельно от боевых: фермер на смене не мешает поднять бойца той же техники. `registerCooldown`
  для них по-прежнему **не** ставит таймер — как только клоны этой техники мертвы, каст снова
  доступен сразу. Медитация — на обычном КД.
* **Сюрикеновые клоны** создаются прямо в `ShadowShurikenEvents` без `sourceAbility`, поэтому не
  блокируют ни одну комбо-технику — их можно кидать при живых клонах.
* **Смерть ничего не отнимает.** Прогресс освоения переживает смерть целиком: капабилити копируется
  на новое тело в `NinjaCapabilityHandler#playerClone` (`deserializeNBT`), а штраф за смерть
  (`Mastery.applyDeathPenalty` и опции `deathPenalty*`) удалён. Геймрул `keepInventory` на прогресс не
  влияет никак — он про предметы, а освоение не откатывается ни с ним, ни без него.

### Медитация (радиус, ёмкость и поток)

* **Радиус линка** растёт по `m`: `50 + (meditationRadiusMax-50)·m³` (до ~512 блоков, ~32 чанка; рост
  заострён к концу). Базовые 50 блоков — общие для обеих пар, чтобы клоны работали не только вплотную.
* **Ёмкость — за каждого живого клона, где бы он ни стоял:** чакра-пара `+25–100` к максимуму чакры
  за клона (линейно по освоению `chakra_charge`), сенин-пара `+25–100` к максимуму сенина за клона
  (линейно по `senjutsu_charging`). Бонус считается по всем живым линкам
  (`Kind.CHAKRA` / `Kind.SENIN`) и снимается, когда клон исчезает; дальность на него не влияет.
  Отдельный «пассивный» бонус за 95% освоения удалён вместе с опциями `meditationPassiveAt` /
  `meditationPassiveCapacity` — он был подмножеством этого правила.
* **Поток внутри радиуса:** чакра-пара даёт `0.2–0.5` чакры/тик за клона (линейно по освоению
  `chakra_charge`) и ускоренный КД. Сенин-пара даёт `0.02–0.12` сенина/тик за клона (линейно по
  освоению `senjutsu_charging`), только пока кастер неподвижен; в открытом Режиме Мудреца не кормит.
* **Радиус нельзя считать через `getEntitiesOfClass`**: он видит только загруженные чанки, а радиус —
  много чанков. Поэтому клон сам **регистрируется** у кастера: `capabilities/mastery/MeditationData`
  (`Map<UUID, Link(dimension, position, expiresAt, kind)>`), `ShadowCloneEntity#refreshMeditationLink`
  каждый тик, `dropMeditationLink` при `pop()`. `ChakraMeditationJutsuAbility#tickAura` берёт
  `Mastery`-радиус, `prune` по `gameTime` (выгруженный чанк не кормит вечно), считает всех живых
  `Kind.CHAKRA` для ёмкости и только попавших в радиус — для потока. `SenjutsuChargingAbility#tickMeditationAura`
  делает то же для `Kind.SENIN`, отдельным циклом. `MeditationData` — server-only, **не** синкается и **не**
  пишется в NBT (умерший кастер медитаций не сохраняет); вид клона при этом лежит в NBT самого клона.
* **Смерть кастера**: `NinjaCapabilityHandler` развеивает достижимых медитирующих клонов (по
  `getLinks()`), остальное чистится тем, что у нового `NinjaData` пустой `MeditationData`.
* **Крафты**: помимо пяти прежних — генератор рецептов руками (датагена нет) дал 52 JSON в
  `data/narutomod/recipes/` (материалы, оружие, броня, 27 повязок, `lonely_march`, `bonsai_tree`).
  Шаблон и таблица — в `docs/mastery-plan.md`.

## Дерево скилов (`skills`)

Глобальное дерево, которое покупается **очками навыка** (их обменивают на ванильный опыт по курсу
10 опыта = 1 очко). Оно и пассивки даёт, и **открывает техники и механики**: у только что ставшего
ниндзя доступны лишь три базовые техники, всё остальное — включая двойной прыжок, рабочие смены,
клоны и стихии — покупается по веткам. Так дерево само рассказывает о механиках мода.

* **Данные** — `skills/Skill.java`: не enum, а обычный класс со **таблицей узлов** в статическом блоке,
  потому что ветки, растущие во все стороны, в enum читались бы плохо. **199 узлов** в **18 ветках**,
  сгруппированных в **4 раздела** (`SkillSection`: `PHYSICAL`, `NINJUTSU`, `SPECIAL`, `DOJUTSU`).
  Раздел — это только группировка: узлов и центра у него нет, привязка живёт на
  `SkillBranch#section()`. Ветки (`SkillBranch`, порядок = порядок подвкладок):
  `CORE`, `ATHLETICS`, `TAIJUTSU`, `MEDICINE` | `FIRE`, `WATER`, `EARTH`, `WIND`, `WOOD` |
  `CLONES`, `SPACE`, `MIND`, `SAGE` | `SHARINGAN`, `BYAKUGAN`, `DHARMA`, `TENSEIGAN`, `RINNEGAN`, `SENRIGAN`. У каждой непустой ветки свой
  **центр** — узел без предков (`root`, `endurance`, `taijutsu`, `technique`, `elem_ember`, `elem_spring`,
  `elem_delving`, `elem_gust`, `elem_sap`, `clone_focus`, `space_anchor`, `mind_focus`, `sage_core`,
  `sharingan_base`, `byakugan_base`, `dharma_base`, `tenseigan_base`, `senrigan_base`, `eye_rinn`), от
  которого расходится вся ветка. Пустая ветка (если такая появится) показывает
  `naruto.gui.skill.section.empty`. **Связей между ветками нет** (линтер это проверяет), а
  **из центра растут только пассивки** — ни одна техника не висит на центре напрямую (ветку открывает
  дешёвая пассивка вроде `clone_focus` или `space_anchor`); и это тоже проверяет линтер. Два вида узлов:
  * `node(path, branch, x, y, cost, effect, amount, требует...)` — пассивка (`SkillEffect` + величина);
  * `unlock(path, branch, x, y, cost, unlockKey, требует...)` — узел-открытие; ключ вида
    `ability:fireball` или `worker:mine` лежит на самом узле (`Skill#unlock()`), а эффект —
    маркер `SkillEffect.UNLOCK`.
  Узел — это ветка, позиция на доске в «шагах сетки» (x/y могут быть отрицательными), цена в **очках
  навыка**, эффект и величина, пути предков и (для открытий) ключ. Плюс два ключа локализации
  (`naruto.skill.<path>.name/.desc`) — больше нигде узел прописывать не надо. `SkillTree` даёт индекс
  `path→Skill`, индекс `unlockKey→Skill` (`hasUnlock`), разрешает предков (неизвестный путь — падение на
  старте, а не молча неоткрываемый узел), проверяет `prerequisitesMet` и суммирует
  `bonus(unlocked, effect)`. `Skill.all()` — единственный вход к списку узлов.
* **Хранение/синк** — `capabilities/skills/SkillData` (множество id изученных узлов плюс запас очков)
  живёт в `NinjaData`, пишется в NBT
  (`SKILLS_TAG`, CompoundTag id→true, числа — отдельным `SKILL_POINTS_TAG`) и переживает смерть; на клиент едет через снимок serializeSyncNBT, `@Sync`/трекер SkillDataSyncTracker не работает.
  Хранятся только id: числа узла берутся из таблицы, поэтому перетюнивание не трогает сейвы.
* **Очки навыка** — `skills/SkillPoints`: курс `XP_PER_POINT = 10` (10 опыта = 1 очко) и
  `affordable(player)` = `ExperienceUtils#currentPoints(player) / XP_PER_POINT`. Цены узлов в
  `Skill.java` — это прежние цены в опыте, поделённые на 10 и округлённые (сумма дерева 5 948 очков ≈
  прежние 40 385 опыта, то есть баланс тот же). Обмен — отдельным пакетом
  `ServerBuySkillPointsPacket(amount)`: неположительное число значит «сколько влезает», сервер сам
  урезает запрос по фактическому опыту, списывает `giveExperiencePoints(-amount * XP_PER_POINT)` и
  зовёт `SkillData#addPoints`. Кнопки `+1` / `+10` / «Все» — внизу слева на доске.
* **Покупка** — клиент шлёт `ServerUnlockSkillPacket(path)`, сервер (`ServerUnlockSkillPacket.Handler`)
  единственный проверяет ниндзя-режим, отсутствие узла, предков и `getSkillData().getPoints() >= cost`,
  затем `SkillData#spendPoints` + `SkillData#unlock`. Экран только просит.
* **Гейт техник** (`abilities/AbilityUnlocks`) — **единственная точка правды**: базовые техники
  (`chakra_charge`, `substitution`, `leap`) доступны всегда, у остальных `isUnlocked` спрашивает
  `SkillTree.hasUnlock(..., "ability:<path>")`. Проверка стоит **на сервере** в обоих пакетах каста
  (`ServerAbilityActivatePacket`/`ServerAbilityChannelPacket`) и в `DoubleJumpAbility#handleCost`, так что
  хакнутый клиент дерево не обойдёт; клиент лишь гасит двойной прыжок в `LocalPlayerMixin` и красит
  закрытые строки в меню J. **Рабочие смены** гейтятся так же: `ShadowCloneJutsuAbility#handleCost`
  отказывает, если у смены (`WorkerJob#unlockKey`, `worker:farm/mine/chop/hunt`) не изучен узел
  (`jutsu.fail.workerlocked`). Инструмент в руке обязателен по-прежнему — без него `jutsu.fail.workertool`.
  То есть по умолчанию **ни одна рабочая смена не доступна**, и даже двойной прыжок надо купить.
  Тот же `handleCost` двойного прыжка проверяет **цену** (`masteryCost(2)` чакры и `5` стамины):
  `performServer` списывает их без вопросов, поэтому без проверки прыжок был бесплатным на пустых
  полосках (пулы уходили в минус и тут же клампились в ноль в `NinjaData`).
  **«Двойной прыжок дважды»** — та же ловушка, что и с любым скопированным из базы кодом: у базы
  есть **своя** пара «клиентский миксин + флаг» — `com.sekwah.narutomod.mixin.client.LocalPlayerMixin`
  (дёргает `narutomod:double_jump`) и `com.sekwah.narutomod.capabilities.DoubleJumpData` внутри базовой
  капабилити, — а у аддона своя (`mixin/client/LocalPlayerMixin` + `narutoaddon:double_jump`). Оба
  миксина встают в одну и ту же инструкцию `LocalPlayer#aiStep` и читают **разные** флаги, поэтому за
  один полёт срабатывали оба: два толчка, два звука, двойная цена, плюс прыжок был доступен без узла
  дерева (базовый миксин гейта не знает). Один триггер обеспечивает
  `mixin/common/BaseDoubleJumpDisarmMixin`: на `TAIL` базового `NinjaData#updateDataServer` он каждый
  серверный тик сбрасывает базовый `canDoubleJumpServer` в `false` (это единственное место, где база
  его ставит, и в NBT флаг не пишется), клиент получает `false` синком и его миксин молчит. Базовая
  `DoubleJumpAbility` остаётся в реестре, но кастануть её больше некому. Правило на будущее: прежде чем
  копировать миксин из базы, сверить `mixins.narutomod.json` — у базы их немного
  (`client.LocalPlayerMixin`, `client.PlayerModelMixin`, `common.TripWireBlockMixin`), и два из трёх
  уже продублированы аддоном (`PlayerModelMixin` и `TripWireBlockMixin` работают вхолостую, но не
  вредят: их эффекты идемпотентны).
  **«Три нажатия на двойной прыжок»** — оттуда же, из скопированного кода. Аддоновый миксин взят у
  базы дословно, вместе с гейтом `DoubleJumpData#diffUpdateTicksClient > 5`: это не «задержка для
  плавности», а ожидание, пока синкнутый флаг сервера «устоится» пять тиков. Счётчик обнуляется на
  приземлении и на каждом синке, поэтому нажатие прыжка в воздухе, сделанное раньше пятого тика
  полёта, **съедалось** — а на земле прыжок обычный, так что приходилось жать 2–3 раза, пока одно из
  нажатий не попадало после пятого тика; при удержании клавиши прыжок срабатывал с задержкой ~0.25 с.
  Теперь прыжок срабатывает **по фронту нажатия**: `mixin/client/LocalPlayerMixin` инжектит после
  `LocalPlayer#aiStep` → `Input#tick(ZF)V` (`@Unique`-поля `narutoaddon$jumpWasDown`/`jumpPressed`,
  фронт считается по свежему `input.jumping`), а сам прыжок требует `jumpPressed && canDoubleJumpClient`.
  `diffUpdateTicksClient` больше не участвует. Удержание клавиши не повторяет прыжок, `clientJump()`
  по-прежнему сразу снимает флаг, так что одно нажатие не тратится дважды. Грабля по пути: `input`
  объявлен в `LocalPlayer`, а миксин наследует `AbstractClientPlayer`, поэтому `this.input` не
  компилируется — читать через `((LocalPlayer)(Object)this).input` (обычная ссылка ремапится в SRG,
  в отличие от `@Shadow`-поля, которому нужна запись в refmap).
  Второе: `@At(target = "Lnet/minecraft/client/player/Input;tick(ZF)V")` — `Input` в 1.20.1 лежит в
  `client.player`, а не в `client.input` (там он только в 1.21); после сборки проверить, что в
  `mixins.narutoaddon.refmap.json` появилось `...Input;tick(ZF)V → m_214106_`, иначе инжект в
  продакшене не найдётся.
  **«В жабе прыгаю бесконечно»** — рассинхрон флага, а не физика. Клиент применял толчок локально и
  сразу гасил свой `canDoubleJumpClient`, а сервер отказывал в касте (FrogState) и оставлял свой
  `canDoubleJumpServer = true`. Через 20 тиков `DoubleJumpData.stuckCheck()` возвращал клиенту
  `true` — и следующий тик давал ещё один воздушный прыжок. Лечение: сервер гасит флаг при любом
  отказе (`DoubleJumpAbility#handleCost`, включая нехватку чакры/стамины), `NinjaData` не
  перевзводит его в жабе, а клиент не толкает тело, если `FrogState.wearsFrogForm` (проверка по
  синканному `hengeEntityType`, потому что `hengeTicks` server-only).
* **Эффекты** (22 + маркер `UNLOCK`) — максимум чакры и стамины прибавляются в
  `NinjaData.getMaxChakra/getMaxStamina`; регенерация чакры/стамины (величина «в секунду» делится на 20),
  `ALL_ROUNDED` (входной узел: чакра + стамина + здоровье сразу) и бонус от еды — в `updateDataServer`;
  скидки цены/КД складываются с освоением в `Mastery.cost/reduceCooldown` (общий кап
  `MAX_REDUCTION = 0.9`), а **здоровье, броня, скорость передвижения и урон атаки** — атрибуты, их пишет
  `events/SkillTreeEvents` (server-only `LivingTickEvent`, модификаторы с фиксированными UUID
  перестраиваются только при смене суммы; `ALL_ROUNDED` идёт в здоровье, но **не** в броню).
  Специфичные для механик эффекты живут там, где сама механика: `CHAKRA_CHARGE_RATE` — в
  `ChakraChargeAbility`; `SUBSTITUTION_REGEN`/`SUBSTITUTION_INVISIBILITY` — в `NinjaData`/подмене;
  `DOUBLE_JUMP_POWER` — в `LocalPlayerMixin`; `CLONE_LIFETIME`/`WORKER_LIFETIME` — в
  `ShadowCloneJutsuAbility`; `SOFT_LANDING` — в `PlayerEvents#livingFall`; `SENIN_MANA`/`SENIN_MANA_REGEN`
  — в `NinjaData`/`SenjutsuChargingAbility`; `SAGE_ENTRY` — в `SageModeAbility`. Ночное зрение
  открывается `UNLOCK`-узлом `mind_nightvision` (ключ `mechanic:night_vision`, спрашивает
  `ChakraSensingAbility`).
* **Заряды подмены** — `MAX_SUBSTITUTIONS`: техника «Замещение» стартует с **одного** заряда
  (`NarutoConfig.maxSubstitutions = 1`), а `NinjaData#getMaxSubstitutions()` прибавляет к нему бонус
  дерева (клэмп в `updateDataServer` идёт по геттеру, не по полю). Четыре пассивки `sub_instinct` →
  `sub_reserve` → `sub_mastery` → `sub_legend` (+1 каждая, в ветке `ATHLETICS` за центром `endurance`)
  доводят максимум до **5**. Как и у стамины, клампить надо по геттеру с бонусами — иначе заряд не
  поднимется выше конфижного. **Старый `config/naruto-mod.toml` помнит прежний дефолт `3`** (в 1.7.10
  база была тройной): код уже стартует с 1, но существующий файл значение не меняет, поэтому «три
  заряда с начала игры» — это конфиг, а не дерево. Лечится правкой `maxSubstitutions` на 1 или
  удалением файла (тогда он перегенерируется с новыми дефолтами).
* **Стамина в дереве** — 15 узлов (максимум и регенерация) разбросаны по `CORE`, `ATHLETICS` и
  `TAIJUTSU`, глубокие тиры — `body_ironlungs` (+40, от `body_lungs`), `body_steady` (+0.4/с), и после
  Восьми врат `body_reservoir` (+60) → `body_heart` (+0.5/с), потому что врата — главный потребитель
  стамины (15 за окно); их же подпирают `gates_stamina` (+30) и `gates_stamina2` (+40) в ветке
  `TAIJUTSU`.
  **Здесь была мина**: `addStamina` и тик-кламп в `updateDataServer` срезали стамину по
  `maxStamina` (поле из конфига) вместо `getMaxStamina()` (с бонусами дерева), поэтому все «+N к
  максимуму» работали только в подписи полоски: набрать больше конфижных 100 было нельзя. Плюс
  конструктор `NinjaData(boolean)` заполнял пулы **перекрёстно** (`stamina = maxChakra`,
  `chakra = maxStamina`). Оба места исправлены; если добавляешь эффект, который может перерасти
  конфижный максимум, — клампь по геттеру с бонусами, а не по полю.
* **Базовая чакра 25** — `NarutoConfig.maxChakra` по умолчанию **25**, а входной узел `root` даёт
  `ALL_ROUNDED` (**+6** чакры, стамины и здоровья сразу). Полное дерево добавляет **+240** чакры, то
  есть с базой и `root` выходит **271**.
  Раньше это число жило только в конфиге аддона, а потолок полосы принадлежит базе: у официальной
  `NarutoMod-1.20-1.8.1` собственный дефолт **100** чакры и **3** подмены (у форка 1.11.0 — 25/1),
  поэтому чистая сборка показывала 100, а все цены техник были рассчитаны на четверть этого.
  Теперь `NarutoConfig.overrideBasePool` (по умолчанию `true`) копирует `maxChakra`/`maxStamina`/
  `maxSubstitutions` аддона в статические поля `com.sekwah.narutomod.config.NarutoConfig`
  (`NarutoConfig#applyBasePool`): база перечитывает их каждый тик в `NinjaData#getConfigData`, так что
  полоса, клампы, геттеры и синк следуют за аддоном. Файл `config/naruto-mod.toml` при этом **не
  правится** — его числа просто игнорируются. Важная тонкость: базовый `NarutoConfig#onLoad/onReload`
  не проверяет, чей конфиг грузится, и сбрасывает эти поля на **любом** `ModConfigEvent`, поэтому копию
  возвращает `events/BaseEnergyPoolEvents` на `EventPriority.LOWEST` — фильтровать по modId нельзя,
  иначе база вернёт свои числа при загрузке конфига любого другого мода.
  Побочное следствие, которое стоит помнить: `ChakraBatteryItem.UPKEEP_RESERVE = 30` и
  `UPKEEP_TOP_UP = 50` — числа из старого баланса, они больше суммы всего пула (25), то есть батарея
  подпитывает полосу с любого уровня чакры, а не «с резерва».
* **Регенерация чакры и стамины теперь тоже аддона.** Базовая ставка `0.4`/`0.05` **за тик** (8/с и 1/с)
  считалась в базовом `NinjaData#updateDataServer`, и из аддона её нельзя было ни замедлить, ни
  затормозить — только прибавить сверху. Хуже: полная модель аддона (конфиг + «выдохся» ×0.5 на 5 с,
  вес брони до −30 %, без веса у мудреца, `чакра-поток` ×4, креатив ×10) лежала в
  `NinjaData#updateDataServer` **аддонного** слоя, который **никто не вызывал**: адаптер тикает слой через
  `updateAddonLayer`. Поэтому `staminaRegen`/`chakraRegen` в `narutoaddon-common.toml` были мёртвыми, а
  полоса шла ровным базовым темпом без тормозов.
  Теперь `overrideBasePool` обнуляет базовые `staminaRegen`/`chakraRegen` и подставляет
  `substitutionRegenRate` из конфига аддона (та же формула `1/(секунды·20)`), а весь расчёт с
  множителями делает `NinjaData#creditBonusRegen` в базовый пул. Паузу после траты (у базы она гейтила
  теперь нулевую ставку) держит сам слой: `AddonNinjaData#useStamina/useChakra` вызывают
  `noteStaminaSpent`/`noteChakraSpent`. Заодно там же заработал множитель цены стамины
  (`staminaCostMultiplier` — грузы и мудрец ×0.5), который раньше применялся только в мёртвом методе.
  Конфиг аддона — **за тик** (0.4 = 8/с); правка на 0.15 даёт 3/с. Аддонный `NinjaData#updateDataServer`
  больше не копия тика, а делегат в `updateAddonLayer`, чтобы второго экземпляра правил не появилось.
  Множитель дерева `substitution_regen` по-прежнему не применяется: у базового `INinjaData` нет сеттера
  количества подмен, только `useSubstitution`.
* **Экран** — `client/gui/SkillTreeScreen`: доска рисуется в своих координатах, затем целиком
  сдвигается/масштабируется (`panX/panY/zoom`, зум колесом к курсору, `MIN_ZOOM = 0.35` — дерево
  большое). **Сверху два ряда вкладок** (`SECTIONS`/`SECTION_BRANCHES`/`BRANCH_NODES`,
  `drawTabs`/`sectionAt`/`branchAt`/`switchSection`/`switchBranch`): верхний ряд — разделы, второй —
  ветки активного раздела; на доске видна только активная **ветка**, узлы и связи фильтруются по ней,
  а переключение сбрасывает панораму на её центр. Пустая ветка показывает
  `naruto.gui.skill.section.empty`. Узлы красятся по состоянию (заблокирован / готов / готов, но не
  хватает очков / изучен).
  Цена на узле сокращается (`1.2k`), полная — в тултипе. **Два кошелька пишутся слева сверху**
  («Очки навыков: N» и «Опыт: N»), а обмен опыта на очки — **кнопками `+1`/`+10`/«Все» слева снизу**;
  **справа снизу — кнопка «К центру»** (`center()`, сброс панорамы и зума). Тап по узлу → покупка,
  перетаскивание → панорама, `onClose` возвращает в `JutsuScreen`.
  * **Рендер нарочно лёгкий** (дерево большое и раньше подтормаживало): позиции, имена и цены всех узлов
    считаются **один раз** в статическом блоке (`NODES`/`NODE_NAME`/`NODE_COST`/`PREREQUISITES`), а не
    каждый кадр; узлы и связи за пределами видимой области **отсекаются** до того, как что-то стоят;
    связи — единственное, чему нужна рисованная линия — кладутся в **один общий буфер** и рисуются одним
    вызовом `guiGraphics.flush()` вместо `fill`-вызова на каждый пиксель; при отдалении линия становится
    **толще** (`cell = ceil(1/zoom)`), поэтому длинная связь стоит меньше квадов. Имена узлов рисуются
    только при `zoom >= LABEL_ZOOM` (0.65) — на мелком масштабе они дороже всего, а имя всё равно есть в
    тултипе.
* **Меню J** — после `Become a ninja` кнопки «стать/передумать» **скрываются**, вместо них появляется
  `naruto.gui.jutsu.skilltree` → `SkillTreeScreen`. Состояние читается из `ninjaModeEnabled` в
  `JutsuScreen.applyState`. Закрытые техники в списке **не прячутся**: строка тускнеет, к имени
  добавляется `naruto.gui.jutsu.locked_suffix`, а процент/полоска освоения заменяются прочерком — так
  игрок видит, что ещё есть чему учиться, и идёт в дерево.
  **Книга новичка выдаётся один раз**: `ServerToggleNinjaPacket` ставит в `NinjaData` флаг
  `handbookGiven` (NBT `handbookGiven`, переживает перезаход), потому что режим ниндзя можно выключить
  и включить снова. Раньше признаком служил только `ninjaModeEnabled`, и каждое повторное включение
  (или двойной клик по кнопке до прихода синка) выдавало ещё один `Shinobi Handbook` — бесконечный
  источник копируемых ванильных книг. Заодно пакет отказывает наблюдателям, как и пакеты способностей.
* **Разделы и ветки** (4 раздела, 17 веток): `PHYSICAL` — `CORE` (запасы и статы: здоровье, броня,
  чакра и её регенерация, скорость, урон, цена и откат — по одной цепочке на стат), `ATHLETICS`
  (стамина, заряды подмены, двойной прыжок, мягкая посадка, ускоренное накопление чакры, хождение по
  воде и сцепление), `TAIJUTSU` (урон рукой, кулак чакры и Восемь врат) и `MEDICINE` (питание и
  регенерация чакрой, чакра-щит, второе дыхание; центр даёт немного регенерации чакры);
  `NINJUTSU` — по одной ветке на стихию (`FIRE`, `WATER`, `EARTH`, `WIND`, `WOOD`), у каждой свой
  центр-подводка (`elem_ember`, `elem_spring`, `elem_delving`, `elem_gust`, `elem_sap`) и только её
  техники; `SPECIAL` — `CLONES` (включая рабочих и походный сундук), `SPACE`, `MIND`, `SAGE`;
  `DOJUTSU` — `SHARINGAN` (глаз, Аматэрасу, Кагуцути), `BYAKUGAN`, `DHARMA`, `TENSEIGAN`, `SENRIGAN` и `RINNEGAN`.
  **Каждая ветка — независимая доска со своим центром; между ветками связей нет.**
  **Раскладка правится без запуска игры**: `tools/skilltree_preview.py` (только stdlib) — сразу и
  линтер, и **редактор доски**. Он парсит `Skill.java`/`SkillBranch.java`/`SkillSection.java`/оба
  `lang`-файла и рисует ту же доску, что в игре (`GRID_X`/`GRID_Y`/`NODE` как в `SkillTreeScreen`), с
  пан/зумом и подсветкой маршрута по наведению. Навигация повторяет игровой экран: **верхний ряд —
  разделы, нижний — ветки активного раздела** (с числом узлов; проблемная ветка подчёркнута красным,
  пустая додзюцу-ветка остаётся кликабельной и пишет «в разработке»). Для шестнадцати досок этого мало,
  поэтому есть ещё:
  * **«обзор»** — все доски раскладываются полками по окну (ширина полки считается от площади и
    пропорций экрана, чтобы карта была квадратной, а не одной длинной колонкой), клик по доске или по
    её узлу открывает ветку; заголовки досок рисуются в экранном масштабе, поэтому читаются на любом
    зуме, а `fit` центрирует карту в свободной от панелей области;
  * **поиск** (Ctrl+F или `/`) по пути, EN/RU-имени, ключу техники и названию ветки: результат
    переносит на нужную доску и выделяет узел, так что искать узел по 199 не нужно;
  * **список узлов доски** в правой панели (клик — перейти), счётчики и суммарные очки по ветке и центру;
  * каждая доска **помнит свой пан/зум**, `[` и `]` листают ветки, `O` открывает обзор; между досками
    можно таскать узлы только через поле «ветка» в карточке — в обзоре перетаскивание выключено.
  На доске узлы можно **таскать** (снап по клеткам, занятые клетки отклоняются), карточка узла правит
  цену/эффект/предков/локаль, `+ узел` добавляет узел рядом, `Ctrl+Z` отменяет, `Ctrl+S` сохраняет.
  Сохранение шлёт всю таблицу POST-ом на `/save` — для этого скрипт запускают в режиме `--serve`
  (проще всего `tools\skilltree_editor.bat`, он же открывает браузер); без сервера страница просто
  скачивает JSON. Файл правок — `tmp/skilltree-edits.json`.
  Линтер (внизу страницы и в `--check`) ловит: дубли клеток (в пределах ветки) и путей, неизвестные
  предки, **межветковые связи**, отсутствие или дубль центра в непустой ветке, линии длиннее двух шагов
  (от центра ветки — четырёх), недостижимые от центра узлы, «техника висит на технике» (у техники
  обязан быть предок-пассивка), дубли ключей-открытий и пустые ключи локализации. **Порядок работы**:
  правки двигаются в браузере → «сохранить» → агент гоняет
  `python tools\skilltree_preview.py --check` → `--apply` (правит `Skill.java` и оба `lang`-файла
  построчно, комментарии и CRLF сохраняя, бэкапы в `tmp/backup/<штамп>/`, невалидный payload
  отклоняется) → смотрит HTML → `build`. Прогон `--apply` на неизменённом файле обязан писать
  `statements updated: 0` — это дешёвый тест, что строка узла собирается ровно так, как лежит в
  исходнике.
  **Связи короткие по построению**: любой узел и его предок стоят не дальше двух шагов сетки (у «спиц»
  от центра ветки — четырёх), иначе на доске протягивалась бы линия через пол-экрана. Внутри ветки:
  цепочка идёт прямой, а два предка одного узла зеркальны относительно него (симметричная «V»). **Техника никогда не висит на технике**: между двумя техниками всегда стоит
  пассивка-«подводка» (`clone_drill`, `elem_ember`, `elem_delving`, `elem_spiral`, `labour_grit` и т. п.),
  поэтому цепочка читается как «техника → тренировка → техника», а покупка не сводится к «следующему
  квадратику рядом». Одна подводка может открывать несколько техник сразу (`clone_drill` — три варианта
  клона, `labour_grit` — три смены, `elem_ember` — четыре техники), поэтому 33 прежние связи
  «техника → техника» закрылись 22 узлами.
  Из-за этого рабочие растут не от центра `CLONES`, а от клона: рабочие — те же клоны, поэтому
  ветка выходит из `clone_storage` через **мостик-пассивку `labour_hands`** (Tireless Hands, +20 стамины,
  36 очков) и только затем открывает `labour_worker` (рабочий-«земледелец», 54). Это тот самый «минорный
  скилл» между клонами и рабочими; при добавлении узла держи те же правила.


## Отладочные команды (`/naruto debug`)

`commands/NarutoDebugCommand.java` — операторский набор (permission level 2, как `/give`), чтобы
проверять поздние техники в чистом мире без гринда. Регистрируется из `NarutoCommands#register`
рядом с `/jutsu`. Всё общение — через `commands.narutomod.debug.*` (en/ru), хардкода строк нет.

| Команда | Что делает |
| --- | --- |
| `points <N>` / `points all` | очки навыка; `all` считает **полную стоимость дерева** из `Skill#cost` (не хардкод 5948) |
| `unlock <узел>` / `unlock all` | открыть узел по пути (`SkillTree.byPath`) или всё дерево + все свитки |
| `resetskills` | `SkillData#reset` — узлы, свитки и очки |
| `mastery <техника> <касты>` / `mastery all max` | `MasteryData#setCasts`; `max` = 1000 кастов (≈0.998 на кривой) |
| `masteryspeed <множитель>` / `masteryspeed reset` | `Mastery#setGainMultiplier` — множитель на **все будущие** начисления освоения; без аргумента показывает текущий, `reset` = 1, `0` замораживает. На уже накопленное не влияет, в сейв не пишется |
| `refill` | чакра/стамина/сенин-мана в максимум; щит, врата, «второе дыхание» сняты |
| `ninja` | переключает `setIsNinja` |
| `scrolls` | `Skill#requiresScroll` + `kirin` (тот самый `AbilityUnlocks#SCROLL_ONLY`) |
| `cooldowns` | чистит `INinjaData#getCooldownEvents()` |

Добавляешь команду — держи её под тем же `.requires(hasPermission(2))` на корне `debug`: проверка
одна на всё поддерево, а не на каждой ветке.

Рядом с `debug` на том же корне `/naruto` висит **не** операторская `menuclick`
(`commands/MenuClickCommand.java`, `MenuClickCommand#node()`, без permission-gate) — переключатель
кликов в меню J для самого игрока: `menuclick` без аргумента переворачивает флаг, `on`/`off` ставят
явно. Флаг — `NinjaData#isMenuClickAll` (NBT-тег `menuClickAll`, входит в снимок serializeSyncNBT; `@Sync` не работает), поэтому
клиент сразу знает, какие строки кликабельны. С ним `JutsuScreen#isClickable` = «изучена и
(контролируема ИЛИ включён clickAll)»: ЛКМ кастует любую технику, ПКМ по-прежнему работает только у
`isMenuControllable` (у одиночного каста нечего «отключать», и подсказка про ПКМ у него не рисуется).

## Вики (`docs/`) — НЕ зона агента

**Сайт агент не правит и не собирает.** `docs/*.html`, `docs/style.css`, `docs/app.js`,
`docs/search-index.js` и прогоны `tools/build_docs_*.py` — отдельная задача, которую владелец
проекта запускает сам. Агент заканчивает работу на коде (Java, ресурсы, `AGENTS.md`) и на этом
останавливается.

Если правка кода меняет то, что написано на сайте (цифры техник, опции конфига, новые механики),
агент **не трогает `docs/`**, а дописывает пункт в `WEBChanges.md` в корне проекта: что изменилось,
какие страницы и секции это затрагивает и что именно надо поправить. Владелец (или бесплатная
модель, которой он делегирует) применяет этот список отдельно и уже там гоняет
`python tools\build_docs_search.py` и `--check`.

Файл `WEBChanges.md` — рабочий, не документация: пункты можно удалять после применения.

Ниже — справка по устройству вики, чтобы правки в `WEBChanges.md` были точными.

Статика для GitHub Pages (файл `.nojekyll` рядом): чистый HTML без сборки, страница — самодостаточный
файл, общий только `style.css` и `app.js`. Страницы: `index` · `install` · `basics` · `techniques` ·
`clones` · `skills` · `mastery` · `items` · `world` · `config` · `faq`; навигация и «шапка» продублированы
в каждой (генератора страниц нет). Правила разметки, на которые опирается `app.js` и поиск:

* секция — `<section id="slug">`, её заголовок — `<h2 id="s-slug">` (якорь для оглавления и ссылок);
* спойлер — `<details class="deep" id="...">`; `app.js#openAnchored` раскрывает его при переходе по
  якорю (и на загрузке, и по `hashchange`), поэтому такими спойлерами сделаны ответы FAQ;
* комбо рисуются `.combo`/`<kbd>`, таблицы — `.tbl`, врезки — `.callout--note|tip|warn`;
* ссылка на общий CSS — `style.css?v=<хеш>`, и метку проставляет сам `build_docs_search.py` (первые
  8 символов sha1 от `style.css`; `--check` ловит устаревшую). GitHub Pages отдаёт `style.css` с
  `Cache-Control: max-age=600`, а перезагрузка переспрашивает только саму страницу, не подресурсы —
  без метки у читателя ещё десять минут живёт старый CSS (именно так «пережил» деплой баг с шапкой
  таблиц). Отдельно бампать ничего не надо: правки `style.css` заканчиваются прогоном
  `build_docs_search.py`;
* шапка таблиц намеренно **не** `position: sticky`: обёртка `.tbl-wrap` прокручивается по горизонтали,
  то есть является скролл-контейнером и по вертикали, а липкий `th` с `top: var(--head-h)` тогда
  отсчитывается от верха обёртки, съезжает вниз на высоту хедера и ложится поверх первой строки
  (в разных движках по-разному, `overflow-y: clip` лечил не везде). Обычная первая строка таблицы
  уехать не может.

Инструменты (оба — stdlib-питон, без зависимостей; гонять `python tools\...`, как и `skilltree_preview`):

* `tools/build_docs_search.py` — собирает `docs/search-index.js` (лениво грузится из `app.js`:
  по записи на секцию и на пронумерованный спойлер) **и** проверяет все `href`/`src` всех страниц:
  существование файла, наличие якоря на целевой странице, дубли `id`, ссылки сайдбара на все страницы.
  Правки страниц заканчиваются прогоном этого скрипта, иначе `--check` (и поиск) покажет устаревший
  индекс; сам файл руками не правится — шапка об этом говорит.
* `tools/build_docs_skills.py` — перегенерирует таблицы дерева скилов между
  `<!-- SKILLS:START -->` / `<!-- SKILLS:END -->` в `docs/skills.html` из `skills/Skill.java` и
  `lang/*.json`; то, что вне маркеров, не трогает. `--check` — тест на устаревание.

Числа на страницах — из кода текущей версии, а не из 1.7.10; при сомнении правится страница, а не
память. Публикуемая вики живёт только в `docs/` — `docs/forgeupdatefile/narutomod.json` руками не трогать.


## Синхронизация данных игрока (ВАЖНО)

* Capability-провайдер аддона — `AddonNinjaData` (`capabilities/AddonNinjaData.java`), а `@Sync`-поля
  объявлены во вложенном классе `NinjaData`. sekclib обходит поля `AddonNinjaData`, поэтому аннотация
  `@Sync` на полях `NinjaData` **ничего не синхронизирует**. Любое утверждение в этом файле про
  «синк через `@Sync`/трекер» — устаревшее; поля едут только через NBT-снимок.
* Реальная синхронизация — NBT-снимком: `network/AddonDataSync.java` (полный снимок при логине +
  дельта каждые 10 тиков по хэшу тега) → `ClientboundAddonDataPacket` → `INinjaData#deserializeSyncNBT`.
* Снимки разделены: `serializeNBT()`/`deserializeNBT()` — сохранение на диск и копирование при смерти
  (в них **нет** сессионных полей); `serializeSyncNBT()`/`deserializeSyncNBT()` — клиентский снимок
  (базовый + сессионные поля).
* Поле, нужное клиенту: добавить в `serializeSyncNBT()`/`deserializeSyncNBT()`. Поле, которое не должно
  переживать перезаход: только туда, **не** в `serializeNBT()`. Серверное поле: никуда.
* В клиентский снимок сейчас входят: `doubleJumpReady`, `gudodamaForm`, `gateCount`, `sageMode`,
  `sixPathsOrbs`, `sealVesselIntegrity`, `sensingRadius`, `nightVisionTicks`, `hengeTarget`,
  `hengeEntityType`, `hengeName`, `absorption`, `toggleAbilities`, `eyeSeninBonus`,
  `enchantSeninBonus`, `seninCapacityBonus`.
* **`maxSeninMana` — не просто конфиг.** Он складывается из настроек, глаз, зачарований, дерева и
  `seninCapacityBonus` от живых клонов сенин-медитации. Последний пересчитывается на сервере каждый
  тик из клонов, которых клиент не видит, поэтому он обязан ехать в снимке. Без него HUD знал меньшее
  «потолок», а `deserializeNBT` зажимал присланный `seninMana` по нему — полоска показывала меньше,
  чем сервер (например, «240/240» вместо «340/340»). В `deserializeSyncNBT` снимок заново применяет
  `seninMana` **после** чтения всех бонусов ёмкости (глаз, зачарование, клоны).

## Грабли, на которые уже наступали

* **sekclib присылает null за ещё не тикнувшие поля.** На `PlayerEvent.StartTracking` sekclib делает
  `CapabilityBroadcaster.broadcastCapToPlayer`, который собирает **все** глобально синкаемые поля
  (`collectEntries(entity, true)`), а не только изменённые. У только что вошедшего игрока трекеры ещё
  не тикали, `sendValue == null`, и пакет кодирует это как «данных нет». Обработчик на клиенте в этом
  случае всё равно зовёт сеттер через method handle: примитивы падают с
  `NullPointerException ... unboxBoolean` («There was a problem setting a value» в логе, поле остаётся
  дефолтным), а **ссылочные поля молча получают null**. Так `toggleAbilityData` пропадал у клиента, и
  `SixPathsOrbRenderer` ронял игру NPE при подключении второго игрока (1.10.0 → фикс в 1.10.1).
  Поэтому в `NinjaData` все вложенные данные (`ToggleAbilityData`, `MasteryData`, `SkillData`,
  `DisabledAbilityData`, `AbsorptionData`, `DoubleJumpData`) берутся только через геттеры, которые
  пересоздают объект, если поле обнулилось, а строки хенге возвращают `""` вместо null. Не
  «оптимизируй» это обратно в `return this.field`, и не читай эти поля напрямую в рендере — только
  через геттер. ПРОВЕРИТЬ: на практике поля `NinjaData` так не доезжают (см. раздел про синхронизацию).

* **`minecraft:alternative` не существует — лут-модификаторы молча умирали.** Восемь из десяти
  `data/narutomod/loot_modifiers/*.json` (`scrolls_tier1..3`, `notes`, `goods`, `relics`,
  `archaeology_common/rare`) использовали `"condition": "minecraft:alternative"` — это условие из
  Fabric/NeoForge, в Forge 47.1.x его нет. Загрузчик пишет в лог
  `Could not decode GlobalLootModifier with json id narutomod:<name> - error: Unknown type
  'minecraft:alternative'` и **выбрасывает модификатор целиком** (не только условие), так что свитки,
  записки, товары, реликвии и археология не попадали ни в один сундук. Правильное ванильное
  объединение «или» — `minecraft:any_of` (тот же массив `terms`; у Forge 47 есть только
  `forge:loot_table_id` и `forge:can_tool_perform_action`, `forge:alternative` тоже нет). Проверять
  лут — по этой строке в `latest.log`, ошибка не видна в игре.
* **Лут покрывал только ванильные сундуки, список которых кто-то набрал руками.** Условие
  `forge:loot_table_id` принимает **один точный id**, поэтому наши модификаторы работали в перечисленных
  ванильных таблицах и больше нигде. В сборке с сотней структурных модов это значит «ничего»: Trial
  Chambers (backport `Trials-Final.jar`) раздаёт награды из `trials:gameplay/vault_loot`,
  `spawner_loot`, `chests/tower_loot`, YUNG's — из `betterdungeons:*/chests/*`, Cataclysm — из
  `cataclysm:chests/*`, Dungeon Now Loading — из `dungeonnowloading:chests/*`, и все они оставались
  пустыми. Плюс из ванильных не были покрыты деревни (кроме кузницы), `jungle_temple_dispenser` и
  `buried_treasure` (там был только археологический модификатор с 20 %).
  Лечение — своё условие `narutoaddon:table_path` (`loot/LootTablePathCondition`): `contains` — список
  фрагментов id, любого из которых достаточно, `not_contains` — фрагменты-исключения. Матчинг идёт по
  строке `namespace:path`. Два новых модификатора: `dungeons.json` (`contains: ["chests/"]`,
  `not_contains: ["narutoaddon:"]`, шанс 0.4, 1–2 предмета) закрывает **любые** сундуки любых модов, и
  `trial_rewards.json` (`contains: ["vault", "spawner"]`, `not_contains: ["narutoaddon:", "blocks/"]`,
  шанс 0.5) — награды испытательных камер. `blocks/` исключён не зря: у Trials есть блочная таблица
  `blocks/trial_vault`, и без этого условия предмет падал бы при каждом сломе блока сейфа.
  **Ловушка на будущее:** не писать фрагмент `"chest"` без слэша — под него попадёт
  `minecraft:blocks/chest`, и вещи начнут дублироваться при сломе любого сундука.
* **Типы урона мода задаются вручную.** Датаген в проект не запускается при сборке
  (`src/generated/resources` пуст), поэтому JSON-ы типов урона (`fireball`, `water_bullet`,
  `gate_backlash`) лежат руками в `src/main/resources/data/narutomod/damage_type/`. Если файла нет,
  `NarutoDamageTypes#getDamageSource` падает с `Missing key in ResourceKey[... narutomod:<name>]`
  в первый же момент, когда снаряд попадает по цели, и **роняет сервер**. Поэтому в
  `NarutoDamageTypes` есть только те ключи, на которые есть JSON (плюс теги `bypasses_*` для
  `gate_backlash`). Добавляешь новый тип урона — сразу пиши и JSON.
* **Ванильная регенерация от еды.** При сытости ≥ 18 и насыщении игрок лечит до 2 HP/с, что больше
  любого слива здоровья в моде. Если технике нужно «сжигать» жизнь (восемь врат), одного урона
  мало — надо гасить и лечение: см. `PlayerEvents#livingHeal` (`LivingHealEvent#setAmount(0)` при
  `getGateCount() > 0`).
* **Измерения — тоже датапак, и тоже руками.** Как и типы урона, кастомное измерение задаётся файлами
  в `src/main/resources/data/narutomod/dimension(_type)/`, датаген для них не запускается. Формат
  сверяй по ванильным данным из `client.jar` (там же, в кэше Gradle, лежат
  `data/minecraft/dimension_type/*.json` и `worldgen/flat_level_generator_preset/*.json`). Если
  `dimension_type` битый или отсутствует, сервер **не падает**: измерение просто не регистрируется, а
  `Server#getLevel(...)` возвращает `null` — поэтому в коде всегда проверяй результат и показывай
  игроку `jutsu.fail.kamui.nodimension`, а не телепортируй «в никуда».
* **Свой `ChunkGenerator` требует реализации больше, чем кажется.** В 1.20.1 кроме `codec()` абстрактны
  `fillFromNoise`, `applyCarvers`, `buildSurface`, `spawnOriginalMobs`, `getGenDepth`, `getSeaLevel`,
  `getMinY`, `getBaseHeight`, `getBaseColumn` **и `addDebugScreenInfo(List<String>, RandomState,
  BlockPos)`** — последний легко забыть: он не имеет диапазона строк в `client_mappings.txt`, но
  именно он даёт ошибку «is not abstract and does not override abstract method». Генератор
  регистрируется как кодек (`DeferredRegister.create(Registries.CHUNK_GENERATOR, MOD_ID)`), а его
  `codec()` — `RecordCodecBuilder` с полем `biome_source` (`BiomeSource.CODEC`), потому что генератор
  обязан получить источник биомов из JSON (`{"type": "minecraft:fixed", "biome": "minecraft:the_void"}`).
  Официальные имена методов и сигнатуры удобно доставать грепом по `client_mappings.txt` из кэша
  ForgeGradle (`mcp_repo/.../joined/downloadClientMappings/client_mappings.txt`), а не угадывать.
* **`LivingSpawnEvent.CheckSpawn` в 1.20.1 больше нет.** Проверка позиции моба в цепочке спавна — это
  `net.minecraftforge.event.entity.living.MobSpawnEvent.PositionCheck` (`@HasResult`;
  `setResult(Event.Result.DENY)` запрещает спавн). Старый `CheckSpawn` из туториалов не компилируется:
  класса `LivingSpawnEvent` в Forge 47 нет (проверено по `forge-...-sources.jar`).
* **`ITeleporter.placeEntity`.** Переброска не-игрока между измерениями — это
  `entity.changeDimension(level, teleporter)`, где `placeEntity(...) -> repositionEntity.apply(false)`
  выполняет **ванильную** логику переноса (патч `Entity.java.patch`: «Forge: Start vanilla logic»), то
  есть сущность уже добавлена в целевой уровень и чанк загружен. Позицию можно выставить после этого
  через `moveTo`. Игрока проще телепортировать `ServerPlayer#teleportTo(ServerLevel, ...)`: у
  `Entity` такой перегрузки нет (в SRG видно только
  `m_264318_(ServerLevel, double, double, double, Set<RelativeMovement>, float, float)`).
* **`player.pick(...)` видит только блоки.** `Entity#pick` строит `ClipContext` по блокам и возвращает
  `BlockHitResult` или `MISS` — `EntityHitResult` из него не приходит **никогда**, поэтому «найди, на
  кого смотрит игрок» через `player.pick` не работает (гендзюцу, хенге и затяг Камуи так и не находили
  цель). Клиент строит свой луч для прицела в рендере, но он недоступен на сервере. Правильный путь —
  `util/Targeting.lookedAtEntity(player, range)`: сначала `level().clip(new ClipContext(..., Block.COLLIDER, ...))`
  до первой стены, затем `ProjectileUtil.getEntityHitResult(shooter, eye, end, box, isPickable, distSq)`
  на этом отрезке. Так луч не проходит сквозь стены и упирается в чужую цель.
  Для «найди блок, на который смотрит игрок» в `Targeting` есть `lookedAtBlock(player, range)`: он делает
  только `level().clip(new ClipContext(..., Block.COLLIDER, ...))` и возвращает `BlockHitResult` (или
  `null`), и этим лучом пользуется техника костра. Смотреть сквозь стены он не даёт — это и нужно.

* **Текстуры предметов/блоков.** В моде они лежат в легаси-папках `textures/items/` и `textures/blocks/`
  (множественное число, как в 1.7.10), а в 1.19.4+/1.20.1 атлас собирается из директорий
  `textures/item/` и `textures/block/` (единственное число) плюс описаний атласа. Поэтому в моде есть
  `src/main/resources/assets/minecraft/atlases/blocks.json` с `directory`-источниками на `items/` и
  `blocks/`. Без него в логе 79 предупреждений `Missing textures in model ...` и все предметы
  фиолетово-чёрные. **Описание атласа обязано лежать в namespace самого атласа** (`assets/minecraft/atlases/blocks.json`);
  файл в своём namespace (`assets/narutomod/atlases/blocks.json`) не читается вообще (проверено:
  `SpriteResourceLoader.create` ищет `atlases/<path>.json` в namespace атласа, а `getResourceStack`
  склеивает описания из всех паков — поэтому ванильные источники при этом не теряются).
* **Переводы строк.** На машине `core.autocrlf=true`, из-за этого ломался `version.txt` (в версии
  попадал `\r`, и Gradle не собирал jar). Лечится `.gitattributes` (LF для `version.txt`, CRLF для
  `*.bat`) и `replaceAll('[\\r\\n]', '')` в `build.gradle`. Не откатывать.
* **Порядок аргументов `Goal`.** У `Goal` без флагов (`CloneUseShieldGoal`) приоритет не важен для
  параллельного запуска, но голы, которые борются за руки (`startUsingItem`), нужно разводить условиями,
  иначе один голос навсегда блокирует второй.
* **`@Override` на `performRangedAttack`** требует `implements RangedAttackMob`: в 1.20.1 `Mob` его не
  реализует (в отличие от `AbstractSkeleton`).
* **`noPhysics` у игрока ваниль сбрасывает каждый тик.** `Player#tick()` начинается с
  `this.noPhysics = this.isSpectator()`, а движение (`aiStep`) идёт позже в том же `tick()`. Поэтому
  «пройти сквозь стену» нельзя включить из `TickEvent.PlayerTickEvent` (ни START, ни END — START
  раньше сброса, END позже движения): флаг не доживает до шага. Рабочий хук — `LivingEvent.LivingTickEvent`
  (`LivingEntity#tick` — уже внутри `Player#tick`, после сброса, до `aiStep`). Так же нужны **обе
  стороны**: сервер авторитетен по позиции лишь формально, клиент считает коллизии сам и выталкивает
  игрока из стены. Флаг состояния живёт в `toggleAbilityData` (едет на клиент через NBT-снимок serializeSyncNBT, не через `@Sync`), так что клиент знает о стойке.
* **`Component.keybind` следует раскладке клавиатуры.** Внутри он берёт имя клавиши через
  `GLFW.glfwGetKeyName`, поэтому на русской раскладке `C V B` приходят кириллицей (с/м/и, что визуально
  похоже на C/M/H) — в меню техник это выглядело как «C H M». Код клавиши от раскладки не зависит,
  поэтому буква вычисляется из `InputConstants.Key#getValue()` (A–Z = 65–90, 0–9 = 48–57), а fallback
  на `getDisplayName()` остаётся только для не-букв. Так делает `JutsuScreen#keyLetter`.
* **`ChunkGenerator#applyBiomeDecoration(WorldGenLevel, ChunkAccess, StructureManager)`** — первый
  параметр `WorldGenLevel` (`net.minecraft.world.level.WorldGenLevel`), **не** `WorldGenRegion`;
  перепутаешь — получишь «does not override or implement a method from a supertype». Переопределение
  в no-op нужно, если генератор сам кладёт рельеф: иначе биомные фичи (`the_void` →
  `minecraft:void_start_platform`) дорисовываются поверх и в измерении появляется «каменный потолок».
* **Навигация мобов к сплошному блоку — путь в никуда.** `PathNavigation#moveTo` на координаты
  блока, в котором стоит `BLOCKED`-нода (бревно, камень, любой блок с коллизией), молча возвращает
  «пути нет», и моб просто стоит. Грядки/факелы/трава (без коллизии) работают, а вот бревно — уже нет:
  именно на этом рабочий-лесоруб «зависал» с топором. Идти надо в **проходимого соседа** цели (см.
  `WorkerBlockGoal#standPosition`), а недостижимые цели отсеивать заранее (`hasStand`). Тот же капкан
  ждёт любой другой «подойди и сломай блок» гол (`WorkerMineGoal`, `WorkerChopGoal`). Отдельный случай —
  **шахтёр**: ему `needsStand` переопределён в `false`, а `WorkerBlockGoal#clearPath`/`afterClear` дают
  пробить первый камень перед рудой и войти в нишу (см. рабочие смены).
* **Access transformer не доезжает до compile-classpath — брать mixin-аксессор.** `accessTransformer =
  file('src/main/resources/META-INF/accesstransformer.cfg')` в `build.gradle` есть, но новые строки в нём
  на компиляцию не влияют: `forge-1.20.1-47.1.62_mapped_official_1.20.1.jar` собирается из
  `injected.jar` отдельной задачей, и приватные поля там так и остаются приватными (`javap` показывал
  package-private `cookingProgress` в `AbstractFurnaceBlockEntity` даже с AT-строкой). Проверено на
  попытке открыть поля печки. Рабочий путь — **mixin-аксессор**: `@Mixin(Target.class)` +
  `interface` с `@Accessor("field")`/сеттерами (см. `mixin/common/AbstractFurnaceAccessor`), он ещё и
  ремапится через refmap (`cookingProgress → f_58318_:I`), то есть корректен после обфускации. Не
  полагаться на reflection по Mojang-имени: в продакшене поле зовётся SRG (`f_58318_`), и такой код
  молча не найдёт поле.
* **Миксин на метод базового мода: в релизном jar имя SRG, если метод переопределяет MC-метод.**
  `getRepairIngredient` в `NarutoArmorMaterial` реализует `ArmorMaterial`, поэтому в universal-jar базы
  он `m_6230_`, а в deobf-jar воркспейса — по-человечески. Собственные методы и поля мода
  (`updateDataServer`, `triggerAbility`, `addAbilityStarted`, `maxChakra`, `JUTSU_C_KEY`) в релизе **не**
  переименовываются, на них `remap = false` верен — проверять `javap` по реальному
  `mods/NarutoMod-...-universal.jar`, а не по `libs/*-deobf.jar`. Refmap этот случай не закрывает: он
  строится по мейппингам Minecraft, класса мода там нет (с `remap = true` AP всё-таки пишет запись
  `getRepairIngredient -> m_6230_`, но dev-ран её не откатит: `createSrgToMcp/output.srg` знает только
  `ArmorMaterial`/`ArmorMaterials`). Приём, который работает в обеих сборках — перечислить оба имени и
  поставить `require = 0`: лишний селектор просто ничего не находит (у селектора по умолчанию min-match
  0, фатальной бывает только проверка `require`). Так сделан `BaseArmorMaterialRepairMixin`; с одним
  dev-именем он валил запуск собранной сборки на `common_setup` базы
  (`InvalidInjectionException: could not find any targets matching 'getRepairIngredient'`).
* **Растяжка «бумажная бомба на конце нити» — это миксин, и ванильные пути у неё разные.**
  `TripWireBlockMixin` умеет две вещи: `shouldConnectTo` (HEAD, отдаёт `true` для бомбы, иначе
  ваниль вообще не считает её концом нити) и `detonateAttachedBombs` на `RETURN` у **`updateSource`**.
  `updateSource` вызывается из `onPlace` (непитанное состояние) и из `onRemove` (состояние там уже
  форсируется в `POWERED = true`), поэтому взрыв вешается именно на снятие/постановку нити, а не на
  «кто-то прошёл». Обход идёт по **всем четырём** горизонтальным направлениям на `WIRE_REACH = 42`
  (ванильные `SOUTH`/`WEST` не покрывают бомбу с другой стороны разрыва), и взрывается **каждая**
  бомба на конце, а не только та, что стоит на месте сломанного блока. Бомба снимается через
  `level.removeBlock(..., false)` после `spawnPaperbomb`, иначе сущность и блок дают двойной взрыв.
  `(Block)(Object)this` в миксине не работает — брать блок из `state.getBlock()`.
  **Порядок важнее правки**: у базы есть свой `TripWireBlockMixin` (из её же `mixins.narutomod.json`), он
  встаёт в тот же `updateSource`, и в нём `removeBlock(blockpos, ...)` вместо `checkOpposite` — вторая
  бомба остаётся блоком и взрывается вторым обработчиком ещё раз. Поэтому наш миксин объявлен с
  `priority = 500` (база — 1000): миксины с **меньшим** приоритетом применяются раньше, наш коллбек
  выполняется первым, снимает все бомбы с нити — и базовый обработчик уже ничего не находит.

---
# Волна 1 (26.10.2026): метки, дерево и грабли

Новые техники первой волны (бьякуган-линия тенкецу, дальнозоркость/морок, чакра-след и внушение,
стазис/разоблачение Джоугана, печать передачи и тяжесть небес, Кай/Нэмури, клон-приманка/медик, паёк,
отравленные иглы, сюрикен-тень, мокутон-рост, полив, поступь ветра, стойка вьюка) держатся на общих
правилах; всё, что ниже, сэкономит время следующей волне.

* **Одна точка для «марок во времени» — `events/TechniqueMarkEvents`.** Техника пишет в
  `entity.getPersistentData()` метку `narutomod:<fx>_until` (game time), а эффект, который нельзя
  выразить ванильным зельем, включает этот обработчик: `node_rupture` (нет HP/чакра-регена),
  `suggestion` (моб не берёт кастера целью), `nemuri` (сон и пробуждение от удара), `kai_immunity`,
  `decoy`/`medic` для клонов, `stasis` для снарядов, `heaven_weight` (запрет прыжка),
  `carried_entity` (переноска). Новые эффекты такого рода добавлять сюда, а не в класс техники.
* **Скидка «Внушения» живёт на конкретном торговце, а не на игроке.** `SuggestionAbility` пишет
  торговцу в `getPersistentData()` метки `narutomod:suggested_price_until` (game time, минута) и
  `..._owner` (UUID кастера). Скидку применяет `mixin/common/SuggestedTradeMixin` к `MerchantMenu`:
  в конструкторе (сервер) — `addToSpecialPriceDiff(-discount)` по каждому офферу, в `removed` —
  сброс `specialPriceDiff` (у жителя это и так делает `stopTrading`, у странствующего торговца
  своего сброса нет). Порядок важен: `Villager#updateSpecialPrices` вызывается **до** открытия меню
  и уже добавил скидку за репутацию, наша ложится сверху; офферы уходят клиенту после конструктора
  (`Merchant#openTradingScreen`), поэтому цены в окне уже со скидкой.
  **Скидка растёт с освоением:** `discountShare = 0.30 + 0.60 * ((m_suggestion + m_sharingan) / 2)`,
  где `m` — `Mastery.level` по id `narutoaddon:suggestion` и `narutoaddon:sharingan` (именно addon-
  namespace: константы `ID` у техник — `narutomod:`, а касты пишутся под ключом реестра). На нуле —
  треть цены, на полном освоении обоих — 90 % (десятая часть); на оффер
  `max(1, floor(share * базовая цена))`, а сам оффер клампится минимум в 1 предмет, так что
  бесплатно не бывает. Освоение Шарингана капает за каждое открытие глаза (`recordMastery` в
  toggle-ветке), освоение «Внушения» — за касты.
  Герой деревни больше не выдаётся: скидка не глобальная, подарков нет, другой игрок у того же
  торговца платит полную цену.
* **Клон-приманка живёт по метке, а не по lifetime.** Голый конструктор `ShadowCloneEntity` даёт
  500 тиков; хук удаляет клона по `decoy_until`. Клон-медик лечит только владельца и тратит
  `medic_healed` (float), после 8 HP уходит.
* **Дерево: техника не может висеть на технике.** `tools\skilltree_preview.py --check` требует
  пассивную предпосылку и ровно один центр на ветку; связь длиннее 2 клеток — ошибка «long link».
  Поэтому ветки тенкецу/шарингана/клона висят на ближайших пассивах, а не друг на друге.
* **`TickEvent.LevelTickEvent`, а не `LivingTickEvent`, для не-живых.** Снаряды, ТНТ и падающие
  блоки не приходят в `LivingTickEvent`; стазис держится раз в 10 тиков обходом
  `level.getEntities().getAll()` (дёшево, потому что проверяется только метка).
* **`setSharedFlag(7, false)` и `stopFallFlying()` недоступны с `LivingEntity`** — элитру гасит
  ваниль, а «тяжесть» просто прижимает дельту вниз; не тратить на это миксин.
* **`ParticleTypes.FALLING_DUST` требует `BlockParticleOption`** — для пыли без блока брать `CLOUD`.
* **Шаг вверх в 1.20.1 — атрибут `ForgeMod.STEP_HEIGHT_ADDITION`**, а не `setMaxUpStep`: только
  атрибут синкается клиенту, который предсказывает движение; `setMaxUpStep` оставит клиент на 0.6.
* **Дальнозоркость — клиентский FOV.** `client/ClientFarsightHandler` слушает
  `ViewportEvent.ComputeFov` и читает синканный `ToggleAbilityData`, поэтому серверу не нужен пакет;
  вход/выход плавные (6 тиков), третий вид и зум-труба игнорируются.
* **Кай режет иллюзию в `GenjutsuEvents#apply`** по метке `narutomod:kai_immunity_until`; иначе
  повторный каст в те же 2 секунды проходит.
* **`suition` → `suiton`.** Опечатка в id полива исправлена до фиксации: `suiton_watering`.
* **Комбо — только цифры 1–3.** `NarutoKeyHandler` собирает комбо из трёх клавиш (1=C, 2=V, 3=B) и
  `JutsuScreen#keyLetter` для прочих цифр печатает сам символ. Комбо вида `232241` регистрируется, но
  набрать его нельзя. Вся раскладка теперь в `abilities/ComboLayout.java`; она применяется и к карте
  аддона, и к базовой карте, а `ComboLayout.validate()` на старте ловит дубли, дырки в коротких слотах,
  тройки вне `{111,222,333}` и 5-клавишные без 4-префикса. Проверка без запуска игры:
  `python tools/jutsu_index.py --layout`.
* **Иллюзии Шарингана живут в своих обработчиках.** `events/SharinganIllusionEvents` держит Изанаги
  (отмена смертельного удара, 40 % HP, слепота 45 с), Изанами (три удара одной рукой → петля) и
  Котоамацуками (моб не берёт кастера целью). `events/GenjutsuExtraEvents` — Наракуми, Джубаку Сацу
  (первый урон ×1.2 снимает корни) и Утаката (срыв канала через
  `INinjaData#setCurrentlyChanneledAbility(player, null)`). Восстановление ИИ проверяет все четыре
  метки удержания (jubaku/utakata/nemuri/tsukuyomi), иначе перекрывающиеся станы освобождают друг друга.
* **Клоны не шлют `LivingDeathEvent`.** `ShadowCloneEntity#die` не вызывает `super.die()`, поэтому
  смерть клона ловится только на `LivingDamageEvent` (`getHealth() - getAmount() <= 0`). На этом
  держатся взрыв глиняного клона и замедление от грязевого.
* **Водяной клон** живёт на метке `narutomod:water_clone_until` и поводке 24 блока; урон ×0.4
  считается в `CloneVariantEvents` по атакующему/жертве-клону.
* **Линтер дерева не видит цифры в имени родителя.** `tools/skilltree_preview.py` парсит строки в
  кавычках регуляркой `[a-z_:]+`, поэтому `"byakugan_wide2"` как *предпосылка* теряется: узел
  становится «вторым центром» ветки. Для родителей выбирать имена без цифр (`byakugan_wide`), либо
  править регулярку. Симптом в выводе: `two centres in BRANCH` и лавина `unreachable from ... centre`.
* **Ветка Six Paths** — `SkillBranch.SIX_PATHS`, 15 узлов; ключ локализации
  `naruto.gui.skill.branch.six_paths`.
* **Режим Шести путей держится на открытом Риннегане.** Глаз — ключ не только к открытию, но и к
  удержанию: `SixPathsEvents#onPlayerTick` каждый тик проверяет `RinneganAbility.isActive`, и без глаза
  закрывает режим через `end(...)` + `release(...)` (модификаторы, полёт, орбы, 5-минутный кулдаун).
  Раньше стоял комментарий «режим идёт на своих часах, глаз нужен только чтобы открыть» — и получалось,
  что режим продолжает давать броню, полёт, регенерацию и орбы на теле с закрытым глазом, а строка
  «Шесть путей» в меню J уже спрятана (она требует `rinnegan`). Второе следствие: `susanoo` и
  `six_paths` вместе возможны только в порядке «Сусано (Шаринган) → Риннеган → Шесть путей» — переключить
  глаз, чтобы получить Сусано, уже нельзя, режим закроется.
* **Последняя волна (закрытие чеклиста).** Добавлены `IntentReadingOverlay`, `GateCounterOverlay`
  (счётчик врат читается со стека зелий, т.к. `gateCount` не синкан), 11 кендзюцу/тайдзюцу-техник и
  `KubikiribochoEvents`. Все 186 отмеченных пунктов чеклиста закрыты; финальная проверка —
  `gradlew build`, `skilltree_preview.py --check`, `tmp/final_check.py`, `tmp/check_combos.py`.

## Бьякуган 2.0, Дхарма и Тенсейган

Переработка додзюцу: Джоуган удалён полностью, вместо него — три взаимоисключающие ветки-глаза на
базе `AbstractDojutsuAbility#eyes()` (список глаз: `SharinganAbility`, `ByakuganAbility`,
`RinneganAbility`, `SenriganAbility`, `TenseiganAbility`, `DharmaEyeAbility`). Открытие одного глаза
закрывает остальные (`closeOtherEyes`) и снимает их бонус (`clearEyeBonus`). Каждая ветка — 12 техник
(36 всего) + пассивки, все гейтятся базовым глазом через `AbilityUnlocks.BASE_REQUIREMENTS`
(`ability:byakugan` / `ability:dharma_eye` / `ability:tenseigan`). Комбо — только цифры 1–3. Часть техник
собрана в группы (базовое комбо × 3 модификатора click/shift/hold), часть владеет отдельным комбо —
см. таблицы ниже. Освободившиеся 5-значные комбо заняли 10 перенесённых техник (см. ниже).

### Централизованная раскладка комбо (`ComboLayout`)

`abilities/ComboLayout.java` — единственный источник правды. `NarutoAddonMod.commonSetup` сначала
выкидывает из **базовой** `COMBO_MAP` записи базовых двойников (`narutomod:fireball`, `water_bullet`,
`substitution`, `chakra_charge`, `water_walk`) по пути, затем кладёт туда комбо из таблицы; так
перенос комбо не оставляет старую базовую копию на прежних клавишах. `NarutoAbilities.registerKeyCombos`
строит по той же таблице карту аддона для меню, `JutsuCommand` читает её же. Собственные
`defaultCombo()` в классах остались только запасным значением, таблица их перекрывает.

Правила раскладки: частое — короче; глаза и режимы на 3–4, потому что включаются и из меню; редкие
утилиты — на 4–5. Заняты **все** комбо длиной 1–3 (3 + 9 + 27), остальные 62 на 4 и 3 на 5.
Троек всего три и они неизбежны, пока заняты все 3-клавишные: `111`, `222`, `333` — на безопасных
стойках. Все 4-клавишные с тройкой внутри оставлены пустыми; 5-клавишные имеют занятый 4-префикс.

Короткие слоты:

| Клавиши | Комбо |
| --- | --- |
| 1 | `1` chakra_charge, `2` chakra_fist, `3` water_walk |
| 2 | `11` shadow_clone, `12` substitution, `13` water_bullet, `21` chakra_dash, `22` rasengan, `23` adhesion/thread, `31` chakra_feeding, `32` kai, `33` palm_block |
| 3 | `111` silence, `112` fireball, `113` smoke_screen, `121` genjutsu, `122` sharingan, `123` chakra_shield, `131` senjutsu_charging, `132` chakra_sensing, `133` flame_fist, `211` water_hand, `212` henge, `213` elemental_edge, `221` earth_wall, `222` chakra_regeneration, `223` mind_transfer, `231` rasenshuriken, `232` vacuum_blade, `233` chibaku_tensei, `311` wide_dig, `312` body_adaptation, `313` byakugan, `321` rinnegan, `322` dharma_eye, `323` senrigan, `331` tenseigan, `332` drunken_fist, `333` kamae |
| 4 | `1322` kirin |
| 5 | `21231` suiton_watering, `23112` beast_carry, `23121` storage_chest |

`1322` (Кирин) и `232` (вакуумный клинок) поменяны местами: клинок достаётся в разгар боя и должен вводиться быстро, а Кирин бьёт по площади раз в полминуты и может стоить длинного ввода.

### Единая сетка комбо (актуально)

Все шесть веток-глаз используют одни и те же рабочие комбо: **`3112` / `3113` / `3121` / `3321`**, каждое — тап / шифт / удержание. Одно и то же сочетание у разных глаз значит технику своего слота; какую именно — решает `ComboGroup.resolve(..., INinjaData)` по активному глазу или режиму. Комбо открытия глаз — по `ComboLayout`: Шаринган `122`, Риннеган `321`, Бьякуган `313`, Дхарма `322`, Тенсейган `331`, Сенриган `323`.

| слот | Бьякуган | Тенсейган | Шаринган | Риннеган | Дхарма | Сенриган |
| --- | --- | --- | --- | --- | --- | --- |
| `3112` тап | juken_stance | flesh_rupture | kurai | black_rod | armor_collapse | senrigan_pulse |
| `3112` шифт | juken_purge | — | suggestion | naraka_path | — | senrigan_deathmark |
| `3112` удержание | sixty_four_palms | zero_gravity | chakra_trail | outer_chains | space_drill | senrigan_deathstep |
| `3113` тап | rotation | orb_shot | kagutsuchi | asura_missiles | black_rod_throw | senrigan_sight |
| `3113` шифт | circular_block | orb_cocoon | — | — | dimension_banish | senrigan_freecam |
| `3113` удержание | rotation | orb_shot | amaterasu | universal_force | — | — |
| `3121` тап | air_palm | projectile_reflect | illusory_double | outer_armor | sewing_pocket | senrigan_evasion |
| `3121` шифт | eight_trigrams_collapse | gravity_press | izanagi | item_attraction | dimension_step | senrigan_flight |
| `3121` удержание | chakra_grip | telekinesis_loot | kotoamatsukami | momoshiki_absorption | sewing_lock | — |
| `3321` тап | palm_lance | otsutsuki_will | susanoo | limbo | size_shift | senrigan_world |
| `3321` шифт | byakugan_sonar | gravity_well | tsukuyomi | — | cube_summon | senrigan_guidance |
| `3321` удержание | — | golden_wheel | izanami | chakra_transfer | size_shift | — |

Слот `3113` делится Тенсейганом и режимом 6 путей: `gudodama_launch` / `gudodama_form` идут первыми в списке групп и выигрывают, пока режим 6 путей активен. Режим может дожить до смены глаза, поэтому на время его работы слот `3113` принадлежит шарам 6 путей, а не текущему глазу. `gudodama_guard` слот больше не занимает: у щита своё комбо `2313` и `ComboGroup.require("gudodama_guard", "six_paths_mode")`, поэтому в меню он появляется только при открытом режиме.

**Бросок сфер — канал с залпом** (21.11.2026). Раньше `gudodama_launch` был INSTANT: тап и удержание делали одно и то же, а удержание слота `3113` уходило щиту. Теперь бросок — CHANNELED по образцу тенсейгановского `orb_shot`: тап (`MIN_ACTIVATE` → `handleCost(-1)` + `performServer(-1)`) бросает одну сферу; удержание каждые `ORB_INTERVAL = 10` тиков тянет из запаса ещё одну (каждая — 40 чакры и одна сфера запаса) и на отпускании бросает все разом узким веером (`2°` между сферами, `ChakraOrbEntity.launch(..., Vec3 direction)`). Каждая сфера бьёт на полную, поэтому залп из N наносит в N раз больше. Когда запас кончился, канал просто перестаёт расти, а игрок сам решает, когда отпустить. КД 1 с регистрируется в `performServer`, а не в activate-пакете (каналы туда не ходят). Освоение — `recordMasteryCredit` по тикам, `recordMastery` пустой.

Гравитационный крюк удалён как отдельная техника. Если изучен Тенсейган (`ability:tenseigan`), Чакра-нить сама тянет дальше (48 блоков вместо 32) и быстрее (×1.4).
Требование к глазу/режиму задаётся на каждую технику через `ComboGroup.require("technique", "toggle")`; то же самое проверяется на сервере в `ComboRequirement` (activate-пакет — кроме выключения уже идущей стойки; channel-пакет — только `START`). Без открытого глаза/режима комбо молчит.

Исключения — техники на собственных комбо, тоже требующие глаз: `gravity_drill` (`3122`, Тенсейган), `chibaku_tensei` (`233`, Риннеган), `rinnegan_prison` (`1232`, Риннеган).

### Три ветки-глаза

| Ветка | Базовый глаз (комбо) | SkillBranch | Зависимость |
| --- | --- | --- | --- |
| 1. Бьякуган | `byakugan` (`313`, click) | `BYAKUGAN` | — |
| 2. Дхарма (Додзюцу Дхармы) | `dharma_eye` (`322`, стойка) | `DHARMA` | независима |
| 3. Тенсейган | `tenseigan` (`331`, click) | `TENSEIGAN` | гейтится узлом `tenseigan_eye`, база `ability:byakugan` |

Джоуган удалён полностью. Три его техники перенесены: `dimension_step` переписан в порталы «Врата»
(комбо `3212`, click), `sewing_pocket` (`3212`, hold), `sewing_lock` (`3221`, click). Удалены классы `JouganAbility`,
`JouganPhaseAbility`, `JouganStasisAbility`, `JouganUnweaveAbility`, `ChakraSeverAbility`,
`ChakraShearAbility`, `StructureCutAbility`, `SealPortalAbility` и `events/JouganEvents`;
`events/JouganExtraEvents` вычищен и переименован в `events/SewingEvents`. Удалены `SkillBranch.JOUGAN`,
узлы `jougan_*`, `scroll_jougan`, `NarutoConfig.jouganEnabled`, lang-ключи `jougan*`.

### Таблица комбо

> Таблицы ниже описывают раскладку до перехода на единую сетку и оставлены как история. Актуальные комбо — в разделе «Единая сетка комбо (актуально)» выше.

#### Ветка 1 — Бьякуган

Отдельные комбо (вне групп):

| комбо | техника | поведение |
| --- | --- | --- |
| 3111 | byakugan | стойка глаза; пока открыт **и зажата последняя клавиша комбо** (C) — колесо мыши приближает 1×–10×, отпустил — вернулось к 1×. Отдельной техники `byakugan_farsight` больше нет (она осталась только carrier-ом групп) |
| 31121 | byakugan_sonar | удар по блоку: варден-пинг (`WARDEN_SONIC_BOOM`, `SONIC_BOOM`) и подсветка руд `forge:ores` в радиусе 24 |
| 3113 | circular_block | парирование |
| 31131 | palm_lance | рывок-копьё |
| 31132 | rotation | удержание — купол; тап (`MIN_ACTIVATE`, `ticksActive == -1`) — снимает все дебаффы и переносит их следующим ударом рукой |
| 3121 | air_palm | пустая ладонь |
| 31221 | eight_trigrams_collapse | обрушение горы |
| 31222 | chakra_grip | хватка чакры |

Группа (click / shift / hold):

| комбо | click | shift | hold |
| --- | --- | --- | --- |
| 3112 | juken_stance | juken_purge | sixty_four_palms |

`juken_stance` работает только при открытом Бьякугане: стойка снимается первым же тиком без глаза
(`handleCost`), а меню отказывает заранее через `canStartToggle`. Каждый взмах рукой (в т.ч. по воздуху)
даёт волну: `events/JukenEvents` ловит `swingTime == 1` в `LivingTickEvent` и выбрасывает
`TravellingArcEntity(KIND_JUKEN)` — плавную летящую дугу, как у «Вакуумного клинка» и «Разреза травы»
(`WAVE_RANGE = 5.0`, полуугол `15°` = полный раствор `30°`). Волна несёт **урон руки**:
`ATTACK_DAMAGE × (0.2 + charge² × 0.8)`, дальше удар идёт обычным `LivingHurtEvent`, поэтому бонусы
Мягкого кулака применяются ровно один раз. Тело, которое рука уже задела этим взмахом, волна пропускает
(`exemptId` в сущности, метка `narutoaddon:juken_hit_target`/`_at` на игроке) — двойного урона нет.
Заряд запоминается в момент удара рукой (`narutoaddon:juken_hit_charge`): ванильный `Player#attack`
сбрасывает тикер замаха в самом конце, и волна, посчитанная через два тика, иначе получила бы ноль.
**Каждый взмах стоит стамины** (`STAMINA_PER_STRIKE = 8` через `Mastery.cost`, задержка регена 20 тиков):
цену платит тот же `swingTime == 1`, поэтому и удар по телу, и взмах по воздуху обходятся одинаково; если
стамины не хватило, рука всё равно бьёт, но волна не уходит (без сообщения — иначе спам при быстром замахе).

Дальний взгляд берётся **только на удержании**: `ClientFarsightHandler` требует открытый глаз и зажатую
последнюю клавишу комбо (`ByakuganAbility.combo() % 10`, после раскладки это `B`), иначе колесо остаётся
хотбару. Плавность —
как у подзорной трубы: `zoom += (target - zoom) * 0.5` за тик плюс `Mth.lerp(partialTick, oldZoom, zoom)`
в `ComputeFov`, шаг колеса геометрический (`×1.2`). Одиночная цифра комбо — не техника, **если за ней нет
техники в карте**: `mixin/client/KeyHandlerMixin#narutoaddon$dropLoneDigit` тихо сбрасывает её после
`jutsuCastDelay` только когда `NarutoAbilities.getAbilityFromCombo(digit) == null`, иначе удержание `C`
спамило бы «комбо не найдено». Раньше миксин рубил **любую** одиночную цифру — из-за этого `2`
(кулак чакры) и `3` (ходьба по воде) не кастовались с клавиш, хотя из меню работали: обе — TOGGLE,
идут через `checkNonCharging`.
Важно: **тап `313` переключает глаз, а зажим — нет.** `KeyHandlerMixin#narutoaddon$holdEyeForFarsight`
перехватывает `checkNonCharging` и при открытом глазе и зажатой последней клавише не даёт базе кастануть
toggle (иначе удержание гасило только что открытый глаз), сбрасывает комбо и отдаёт клавишу зуму.

**Как рисуется глаз.** `client/renderer/SensingEspRenderer` при `ClientSensingData.isByakugan()` уходит в
отдельную ветку, минуя «телесный» ESP чакра-сенса (`drawShells`/`drawBodies` с очисткой depth-буфера):
- создаёт по `Body` на каждую ближайшую сущность (не больше `MAX_SILHOUETTES = 16`), альфа
  `clamp(1 - distance/visionRadius, 0.15, 0.85) * fade` — глубина читается по яркости;
- `hasLineOfSight` (луч `level.clip` от камеры в грудь, `Block.VISUAL`, `Fluid.NONE`) с кэшем на
  `SIGHT_TICKS = 4` тика: за стеной — силуэт, в прямой видимости — только аура и узлы (тело уже нарисовала ваниль);
- силуэт — это захват геометрии модели в `ShapeCapture` (позиции квадов, без UV/текстур/света) и отрисовка
  аддитивно (`SRC_ALPHA, ONE`, depth test off); цвет по типу: игрок/босс (`maxHealth ≥ 100`) — синий,
  `Enemy` — бледно-красный/пурпурный, остальные — циан/зелёный;
- **яркость намеренно приглушена**: аддитивное смешивание складывает квады, и любой яркий цвет уходил в
  белый — «белых эффектиков» было столько, что картинка не читалась. Сейчас аура `0.10`, гало узла `0.16`,
  силуэт `0.34`, ядро узла `0.55` при цвете `rgb*0.75 + 0.25` (не белее чем на четверть), вены HUD `0.45`,
  `ColorScale` пост-грейда `1.15`. Игрок/босс — `(0.42, 0.70, 1.0)`, а не бело-синий;
- тенкецу — 8 узлов, **взятых с самой модели**: `ShapeCapture.points()` собирает углы захваченных квадов
  (дедуп до 0.01 блока, как `PointCapture` у чакра-сенса), `farthestPoints` сеет первый узел в верхней
  точке (голова) и раскидывает остальные по максимальному расстоянию (кисти, стопы, углы корпуса); если
  рендерер не дался — 8 углов бокса. Ядро узла билбордом, вокруг радиальное свечение (12 сегментов);
- постобработка `client/ByakuganPostEffect` грузит `assets/narutoaddon/shaders/post/byakugan.json`
  (ванильный `color_convolve` + `blit`, холодный десатурирующий грейд) через `GameRenderer.loadEffect` и
  `shutdownEffect` при закрытии; флаг `NarutoConfig.byakuganScreenFx` отключает это вместе с венами;
- HUD `client/ByakuganVisionOverlay` рисует `textures/gui/byakugan_veins.png` (сгенерирован
  `tmp/gen_byakugan_veins.py`, только stdlib) после хотбара, с пульсацией альфы; центр текстуры прозрачный.

**«Глаз не выключается» — две дороги закрытия.** Стойка, включённая из меню, лежит в наборе аддона
(`AddonNinjaData.getToggleAbilityData()`), включённая комбо — в наборе базовой капибилити
(`getBase().getToggleAbilityData()`), и каждая дорога закрытия чистила **только свой** набор. Второй набор
продолжал платить upkeep, `getSensingRadius()` оставался > 0, и клиент честно рисовал открытый глаз, хотя
игрок его «выключил». Поэтому:
- `Player#handleAbilityEnded` (наш `AbstractDojutsuAbility` и мост `AbilityProxy`) зовёт
  `ToggleState.clear(ninjaData, id)` — выметает запись из **обоих** наборов;
- `ToggleAbilityDataGateMixin#narutoaddon$gateToggleStart` (HEAD `addAbilityStarted` базового набора) при
  уже активной стойке не добавляет вторую копию, а завершает её — иначе на глаз, открытый из меню, первое
  нажатие комбо лишь дублировало запись и закрыть его можно было только вторым;
- `network/c2s/ServerAbilityActivatePacket` в ветке TOGGLE проверяет `abilities.contains(...) ||
  ToggleState.isActive(...)` и после `removeAbilityEnded` зовёт `ToggleState.clear` — та же болезнь в
  обратную сторону (открыт комбо, закрывают из меню).

#### Ветка 2 — Дхарма

| комбо | click | shift | hold |
| --- | --- | --- | --- |
| 3211 | size_shift (стойка «Размер», без модификаторов) | — | — |
| 3212 | dimension_step | dimension_banish | sewing_pocket |
| 3221 | sewing_lock (отдельное комбо; канал: зажим шьёт, тап распускает шов) | — | — |
| 3222 | armor_collapse (отдельное комбо) | — | — |
| 3132 | space_drill (отдельное комбо) | — | — |
| 3133 | black_rod_throw (отдельное комбо) | — | — |
| 3333 | cube_summon (отдельное комбо) | — | — |

Глаз ветки стоит отдельным комбо: у Дхармы это `3223` (стойка, вызывается из меню или с клавиш),
`ComboGroup` его не знает и базовый обработчик кастует `dharma_eye` напрямую. Без открытого глаза ни одна
техника ветки не стартует: `abilities/EyeRequirement` держит таблицу «техника → глаз» (9 техник: `size_shift`,
`dimension_step`, `dimension_banish`, `sewing_pocket`, `sewing_lock`, `armor_collapse`, `space_drill`,
`black_rod_throw`, `cube_summon`) и проверяется в **трёх** местах: `CastGate#allows` (это путь клавиш:
базовый обработчик кастует через `AbilityProxy`, а значит через `CastGate`; комбо вне `ComboGroup`, например
`cube_summon` `3333`, идут только так), `ServerAbilityActivatePacket` и `ServerAbilityChannelPacket` (у канала
проверка не применяется к `STOP` и `MIN_ACTIVATE`, чтобы отпускание и отмена не залипали). Закрытие глаза
(`DharmaEyeAbility#handleAbilityEnded`) обрывает уже запущенный канал ветки и передаёт ему `HandleEnded` с
накопленным числом тиков, а также выключает запущенные стойки ветки.

**Дыра: канал по клавишам стартовал без проверок (Чибаку без Риннегана).** У канала две дороги, и
базовая не спрашивает ничего: `com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket` (START)
зовёт `NinjaData#setCurrentlyChanneledAbility` напрямую, а `handleCost` вызывается только в базовом
тик-апкипе. Хуже того, отказ апкипа база трактует как «чакра кончилась» и через тик зовёт
`performServer` с накопленными тиками (`.base_sources`, `NinjaData`, строки ~346-350) — то есть
техника срабатывала **после** отказа. Так Чибаку Тенсей выходил у каста без узла дерева и без
открытого Риннегана: канал открывался, первый апкип отказывал, база строила шар из отказа.
Лечение:
* `mixin/common/BaseChannelStartGateMixin` — `@Inject(HEAD, cancellable, remap=false)` на
  `com.sekwah.narutomod.capabilities.NinjaData#setCurrentlyChanneledAbility`: если передан
  `AbilityProxy` и `AbilityProxy#allowsStart(player, baseData)` (внутри — `CastGate#allows`: узел,
  глаз, выключатель в меню) против, старт отменяется. `null` (конец канала) всегда пропускается,
  иначе каст застрянет в удержании. Только сервер.
* `ChibakuTenseiAbility#performServer` повторяет свой гейт (`chibakuTenseiEnabled` + открытый
  Риннеган): шар — работа глаза, и закрытый в удержании глаз теперь не даёт шару появиться.
Правило на будущее: `CastGate` закрывает **только** те дороги, где кто-то его позвал. Для каналов
базовая дорога зовёт лишь `handleCost` в апкипе, а его отказ всё равно завершается `performServer`
— поэтому любой новый канальный гейт проверять ещё и в `performServer` либо полагаться на миксин
старта.

**Краш `ConcurrentModificationException` в базовом тик-цикле стоек.** База тикает стойки так:
`data.getToggleAbilityData().getAbilitiesHashSet().forEach(...)`, а внутри тела при отказе
`handleCost` зовёт `removeAbilityEnded` — то есть **удаляет из того самого `HashSet`, по которому
идёт обход**. Первый же отказ (кончилась чакра, закрылся глаз, выключили стойку) роняет сервер
`Ticking player` / `java.util.ConcurrentModificationException` в
`NinjaCapabilityHandler.lambda$onPlayerUpdate$2(NinjaCapabilityHandler.java:42)`. Это баг базы, но
аддон его провоцирует постоянно: у его стоек есть настоящий апкип (глаза, плащи, режим мудреца,
полёт Сеннигана), который как раз и отказывает. Лечение — `mixin/common/BaseToggleLoopSnapshotMixin`:
`@Redirect` на оба вызова `getAbilitiesHashSet()` внутри `lambda$onPlayerUpdate$2` (ordinal 0 —
серверная половина, 1 — клиентская) отдаёт **копию** множества, так что обход защищён, а удаление
по-прежнему идёт в живой набор (оно через `removeAbility*`, а не через геттер). Геттер целиком
подменять нельзя: базовый `ToggleAbilityDataSyncTracker` пишет через него декодированный набор
(`.add`/`.addAll`), и копия сломала бы синхронизацию. Цель — скомпилированная лямбда базы (имя
`lambda$onPlayerUpdate$2`, `remap = false`); при обновлении базы миксин должен падать на старте,
чтобы его поправили, а не молча оставлять краш.

**Плащ чакры не блокировал техники с клавиш.** Правило «в сплошной оболочке нет места для другой техники»
(`ChakraCloakAbility#leavesRoomFor` + `jutsu.fail.chakra_cloak.locked`) стояло только в двух наших
пакетах каста — `ServerAbilityActivatePacket` и `ServerAbilityChannelPacket` — и в `ToggleGate` (для
стоек по клавишам). А мгновенные техники и каналы по клавишам идут **базовой** дорогой: её активация
зовёт `AbilityProxy#handleCost`, то есть `CastGate`, где этого правила не было; канал в базовой дороге
вообще стартовал без проверок, пока не появился `BaseChannelStartGateMixin`. Итог: из меню плащ всё
запрещал, а теми же техниками с комбо можно было пользоваться. Лечение: `CastGate#cloakAllows`
(рядом с остальными общими правилами) и вызовы из `AbilityProxy#allowsStart` (старт канала) и из
`AbilityProxy#handleCost` — **только для `ActivationType.INSTANT`**, потому что этот же `handleCost`
каждый тик обслуживает апкип стоек и каналов, и отказ там снимал бы уже надетую стойку, а не запрещал
новую. `KaiAbility` добавлен в исключения `leavesRoomFor`: иначе попавший в гендзюцу в плаще не смог
бы разорвать иллюзию (плащ сам себя и всё утилитарное разрешает).

**Аудит «правило есть в наших пакетах, но не на базовой дороге» (18.11.2026).** Сверены обе дороги
каста: наши `network/c2s/*Packet` (меню) и базовая (комбо → `AbilityProxy` / `ToggleGate` /
`BaseChannelStartGateMixin`). Найдено и исправлено:
* **Печать Бьякугана** (`jutsu.fail.tenketsu`) проверялась только в наших пакетах, поэтому через комбо
  мгновенные техники и каналы кастовались со «сшитыми» каналами. Теперь `CastGate#sealAllows` в
  стартовых ветках: `AbilityProxy#handleCost` для INSTANT и `allowsStart`; у стоек проверка была.
* **Лягушка и гендзюцу для стоек**: `ToggleGate#tryStart` не смотрел `FrogState` и `GenjutsuEvents` —
  стойку можно было включить, будучи жабой или в иллюзии. Добавлены шагом 0.
* **Рука общего комбо** (`ComboRequirement`): наш пакет требовал, чтобы техника из общего комбо
  принадлежала работающему глазу/режиму; через комбо-дорогу можно было стартовать чужую руку (если
  изучена). Теперь `CastGate#comboAllows` в `ToggleGate` (с послаблением «закрываю уже надетую
  стойку») и в стартовых гейтах прокси.
* **Бесплатный каст отказанного канала.** База читает отказ `handleCost` как «чакра кончилась» и через
  тик всё равно зовёт `performServer` с 0 тиков — техника срабатывала, ничего не заплатив (шар Чибаку
  на 20 %, стена, взмах). Теперь `AbilityProxy#endUnpaidChannel`: если CHANNELED отказал на самом
  первом апкипе (`chargeAmount == 0`), канал снимается и `performServer` не вызывается. Отказы на
  поздних тиках оставлены как есть — это осознанное «доделать на то, что успело накопиться».
* **Мёртвые КД у каналов**: framework вообще не спрашивает `Ability.Cooldown` для каналов. Восемь
  техник заводят КД вручную (`EarthWall`, `MindTransfer`, `OrbShot`, `SixtyFourPalms`, `SewingLock`,
  `StorageChest`, `RinneganPrison`, `ChakraTransfer`), а **`Amaterasu`** и **`KusaGiri`** — нет, их КД
  (400 и 100 тиков) не работал никогда. Добавлены проверка на старте (`chargeAmount <= 0`) и
  регистрация в конце (`performServer`; у KusaGiri — только если что-то срезано).
Известное отличие, оставленное сознательно: `Ability#emitNoise` (шум техники для скалк-сенсоров ивардена) зовётся только нашими пакетами; на базовой дороге база шлёт общий `JUTSU_CASTING` лишь при
непустом `castingSound`, поэтому «беззвучные» техники с комбо всё же шумят, а громкие — нет. Чинить
отдельно и осторожно: `performServer` у стоек и каналов зовётся каждый тик, шум оттуда полился бы
потоком.

**Частота структур (18.11.2026).** Было слишком редко: `spacing`/`separation` в чанках стояли
115/48 (АНБУ), 110/45 (Инари), 140/58 (рамен), 170/70 (кузня), 195/80 (додзё), 270/110 (Учиха) —
это 1.8–4.3 тыс. блоков на сетку, реже ванильного особняка (80). Плюс биомные теги покрывали только
ванильные биомы, а в сборке из модовых биомов структура могла не найти подходящего места вовсе —
отсюда «ближайшая в 5800». Стало: `naruto_dungeons` 24/8, `sacred_tree` 30/11, `ramen_stand` 32/12,
`inari_shrine` 56/20, `anbu_camp` 60/22, `swordsmith_forge` 72/28, `samurai_dojo` 80/30,
`naka_shrine` 110/42 (иерархия редкости сохранена, рамен — на уровне деревень). В биомные теги
добавлены форджевские `#forge:is_plains / is_dense / is_coniferous / is_snowy / is_mountain / is_peak /
is_slope / is_sparse` (все существуют в Forge 47, проверено по `data/forge/tags/worldgen/biome/`);
у `sacred_tree` теперь свой тег `has_structure/sacred_tree` вместо `#minecraft:is_forest`.
Грабля: тег, которого нет, молча обнуляет структуру — новые `#forge:*` сверять по jar-у Forge.
Уже сгенерированные чанки не перелечиваются: проверять `/locate structure` в новом мире.

**Второй проход по биомам (18.11.2026), после замеров в мире Beyond Depth.** Проблема была не в
`spacing`, а в том, что мир на 60 % вода. Подсчёт биомов по 54 region-файлам (`tmp/scan_biomes.py`,
4152 чанка): ocean 23.2 %, lukewarm_ocean 11.8 %, beach 10.4 %, plains 10.0 %, deep_lukewarm_ocean 9.1 %,
birch_forest 6.7 %, savanna 6.3 %, river 5.9 %, forest 5.3 %, timeless_grotto 4.3 %, sparse_jungle 2.4 %,
old_growth_birch 1.6 %, jungle 0.6 %, dark_forest 0.6 %. **Снега, гор, тайги и вишни в обследованной
зоне нет вообще** — поэтому додзё (snowy/mountain/taiga) уезжало на 2929 блоков, кузня на 1555, а
святилища привязывались только к редким лесным пятнам. `/locate` в 1.20.1 **учитывает биом**
(`StructureCheck#canCreateStructure` → `findValidGenerationPoint` с проверкой `structure.biomes()`),
так что его расстояния честные, а не «сеточные».

Добавлено во все узкие теги: `#minecraft:is_savanna`, `#minecraft:is_forest`, `#forge:is_plains`,
`#forge:is_sparse`, явные `minecraft:plains/sunflower_plains/meadow`; додзё — ещё `#minecraft:is_forest`
и `#minecraft:is_savanna`; кузня — `#minecraft:is_forest/is_savanna`; Инари — `#minecraft:is_jungle`;
рамен — `#minecraft:is_beach` + `beach/snowy_beach` (приморская лавка). Тематическое ядро (снег у додзё,
горы у кузни, Учиха у Нака) сохранено — новые биомы идут добавкой, а не заменой.

Грабля: `#minecraft:is_snowy` **не существует** (это только `#forge:is_snowy`); сверять теги по
`client.jar` для `minecraft:*` и по `forge-universal.jar` для `forge:*`. Отсутствующий тег молча
обнуляет структуру.

**Третий проход: сетка под водный мир (18.11.2026).** После расширения биомов `/locate` почти не
изменился, и это ожидаемо: в **уже сгенерированных** чанках `StructureCheck#checkStart` читает
сохранённые старты и больше не зовёт `canCreateStructure`, поэтому новые биомы там не работают.
Плюс выяснилась арифметика: мир на ~55–60 % вода, то есть тег срабатывает примерно на 40–45 % площади,
и реальное расстояние ≈ `spacing × 16 / sqrt(доля суши)`. Проверка по прошлым замерам сходится:
рамен 512/√0.4 ≈ 810 (было 830), АНБУ 960/√0.35 ≈ 1620 (было 1583), додзё после расширения
1280/√0.45 ≈ 1908 (стало 1849), полигон 384/√0.5 ≈ 543 (было 567/770).

Поэтому сетка ужата ещё раз (spacing/separation): `naruto_dungeons` 18/6, `sacred_tree` 24/8,
`ramen_stand` 20/7, `inari_shrine` 40/14, `anbu_camp` 44/15, `swordsmith_forge` 52/18,
`samurai_dojo` 56/20, `naka_shrine` 72/26. Ожидаемо: полигон и рамен ~430–460 бл, дерево ~590,
святилища ~1.1–1.3 тыс., Учиха ~1.9 тыс.

Грабля: `/locate` не ищет строго ближайшую — `getNearestGeneratedStructure` идёт кольцами и
возвращает первую валидную, поэтому после смены сетки число может стать даже больше (нашёлся другой
кандидат). Судить по фактической генерации, а не по одному `/locate`.

**Проверка на новом мире (18.11.2026):** аутпост 287, полигон 488, Инари 330, рамен 502, Нака 854,
кузня 1338, АНБУ 1414 — то есть частые в 0.3–0.5 км, как и задумано. Два выброса: священное дерево
1416 при сетке 384 (3.7 ячейки) и додзё 1912 при сетке 896 (2.1). Причины разные: у дерева тег был
только лесной (`is_forest/dense/coniferous`), у додзё — самая строгая проверка площадки в моде
(RADIUS 16, `MAX_DEVIATION` 5 на 32×32). Исправлено: тег дерева расширен до общего набора
(саванна/джунгли/равнины/луг + `#forge:is_*`), у додзё `MAX_DEVIATION` 5 → 7, как у АНБУ и Инари
(куски всё равно сами выравнивают площадку через `clearAndFloor`).

**Ещё один замер в новом мире (18.11.2026).** Додзё после правки площадки: 1912 → 1376 при сетке 896
(лучше прогноза 1560). Стабильны: аутпост 287, Инари 330, полигон 488, рамен 502, Нака 854, кузня 1338,
АНБУ 1414. Священное дерево осталось 1416 — там дело было **не в биомах**: тайга входит в
`#forge:is_coniferous`, а в проверку площадки (`RADIUS 9`, `MAX_DEVIATION 5`) таёжный рельеф не проходил.
Ослаблено до 7, как у остальных. Биомы нового мира: ocean 18.7 %, beach 12.7 %, cold_ocean 10.1 %,
timeless_grotto 10 %, river 6.7 %, lush_caves 4.5 %, deep_cold_ocean 3.6 % → пригодной суши ~34 %
(taiga 15.8, old_growth_pine_taiga 7.6, dark_forest 5.9, forest 3.9). Формула `spacing / sqrt(доля суши)`
подтвердилась и здесь: кузня 832/√0.4 ≈ 1315 (факт 1338), рамен 320/√0.45 ≈ 477 (502), АНБУ
704/√0.4 ≈ 1113 (1414).

Проверка «включена ли стойка» идёт только через `abilities/ToggleState`: стойки живут в двух наборах —
аддона (каст из меню) и базовой капабилити (каст клавишами), и `getToggleAbilityData().contains(...)`
видит лишь один из них. `ToggleState` читает оба, `deactivate` снимает стойку из обоих.

`size_shift` — **одна** техника размера, а не три формы: это канал (`3211`, вне групп). Удержание
открывает «циферблат» — колесо мыши меняет рост 0.5–5.0 (`ServerboundSizeScrollPacket`, состояние =
`getCurrentlyChanneledAbility`), отпускание оставляет размер, а **тап** приходит как `MIN_ACTIVATE`
(`ticksActive == -1`) и возвращает обычный рост бесплатно. Урон и скорость растут
с ростом: `MOVEMENT_SPEED = sqrt(scale)`, `ATTACK_DAMAGE = (scale-1)*2`; камера от третьего лица в
`mixin/client/CameraSizeMixin` отъезжает пропорционально размеру.

#### Ветка 3 — Тенсейган

| комбо | click | shift | hold |
| --- | --- | --- | --- |
| 3311 | tenseigan | gravity_hook | telekinesis_loot |
| 3312 | projectile_reflect | gravity_press | zero_gravity |
| 3321 | orb_shot | orb_cocoon | orb_shot (копит сферы) |
| 3322 | flesh_rupture | gravity_well | — |
| 313 | otsutsuki_will | — | golden_wheel |

### Механизм ввода: ComboGroup / ComboModifierMixin / carrier

У каждой группы три модификатора (`ComboGroup.Modifier`: `CLICK`/`SHIFT`/`HOLD`). Базовый мод
(`com.sekwah.narutomod.abilities.NarutoAbilities`) знает только «комбо → одна техника», поэтому каждая
группа регистрируется в его `COMBO_MAP` под общим **carrier**-ом `narutoaddon:byakugan_farsight`
(канальная техника — чтобы базовый обработчик ждал удержание и сообщал об отпускании). Настоящий выбор
варианта делает `mixin/client/ComboModifierMixin`, перехватывая `NarutoAbilities#triggerAbility(long)` и
`#handleCharging(long, ChannelStatus)`: по базовому комбо и модификатору нажатия он резолвит технику
через `ComboGroup#resolve(long, Modifier)`. Группы регистрируются в `NarutoAddonMod#commonSetup`,
меню техник (`client/gui/JutsuScreen`) показывает одну строку на группу, а shift/hold-варианты
описывает в её тултипе; carrier в списке пропускается.
`dharma_eye` — базовый глаз ветки Дхармы; стоит отдельным комбо `3223` (вне четырёх групп) и кастуется
как обычный тоггл: из меню техник или с клавиш.

На одно базовое комбо теперь можно повесить несколько групп: `ComboGroup.require("technique", "toggle")`
помечает технику доступной только при активном глазе/режиме; `resolve(..., INinjaData)` перебирает
группы в порядке регистрации, первая подходящая — приоритет; сервер повторяет проверку в
`ComboRequirement` (activate-пакет с исключением для выключения стойки, channel-пакет только для START);
меню техник пока показывает все группы, UI — отдельной задачей.

**Освободившиеся 5-значные комбо** (раньше принадлежали техникам глаз, теперь свободны) заняли
10 перенесённых техник: `SealBreakAbility` (31111), `SealVesselAbility` (31112),
`SecondBreathAbility` (31113), `SenriganSightAbility` (31211), `SuggestionAbility` (31212),
`TailedCloakAbility` (31213), `WindStepAbility` (32121), `WindBreathAbility` (32122),
`WaterBreathAbility` (32123), `YinYangHealingAbility` (32231).

На одно базовое комбо можно повесить несколько групп: `BY_COMBO` хранит `List<Group>`, `ComboGroup.require("technique", "toggle")` помечает технику доступной только при активном глазе/режиме, а `resolve(..., INinjaData)` перебирает группы в порядке регистрации — первая подходящая и задаёт приоритет. Сервер повторяет проверку в `ComboRequirement` (activate-пакет с исключением для выключения стойки, channel-пакет только для `START`). Меню техник (`JutsuScreen#buildEntries`) показывает только технику работающего глаза: `requirementActive` скрывает и группы, и собственные комбо с `require` (kamui, kamui_phasing, amenominaka, animal_path, rinbo_hengoku, six_paths_mode добавлены в таблицу), а `tick()` пересобирает список при смене набора открытых глаз/режимов.
`ComboGroup#resolveForCast` (клиент, `mixin/client/ComboModifierMixin`) — отдельный порядок **для ответа игроку**: рука работающего глаза/режима побеждает даже невыученной (сервер назовёт, что разблокировать — `jutsu.fail.notunlocked`), пустой слот работающего глаза даёт `jutsu.fail.combo.noarm` вместо тишины, а без открытого глаза берётся выученная рука (сервер скажет, какой глаз нужен), затем любая. `STOP` канала всегда шлётся по запомненной на `START` руке (`narutoaddon$holdArm`) — иначе закрытый в удержании глаз оставлял канал висеть навсегда.
Меню J: у группы строка на каждую **изученную** руку с пометкой `Shift`/`Hold`; если техника в группе повторяется в двух слотах (`rotation`/`rotation`, `size_shift`/`size_shift`, `orb_shot`/`orb_shot`) — одна строка. Пустые слоты: Byakugan `3321` (hold), Dharma `3112` (shift), `3113` (hold), Tenseigan `3112` (shift), Sharingan `3113` (shift), Rinnegan `3113`/`3321` (shift), Senrigan `3113`/`3121`/`3321` (hold), `23` (shift). Все 64 руки групп имеют узел в дереве (проверено скриптом).

### Пассивные системы и их файлы

Ветка 1 (Бьякуган):
* `mechanic:anatomical_scale` — счётчики убийств по типу моба, урон Мягкого кулака до ×5.
  Файлы: `capabilities/scale/AnatomicalScale.java` + `events/AnatomicalScaleEvents.java`.
* `mechanic:enemy_chakra_pool` — скрытый пул чакры у любой `LivingEntity`, пороги дебаффов 75/50/25/10/0 %.
  Файлы: `capabilities/enemychakra/EnemyChakra.java` + `events/EnemyChakraEvents.java`.
* `mechanic:surgical_extraction` — копание голой рукой = шёлковое касание.
  Файлы: `events/SurgicalExtractionEvents.java`.

Ветка 2 (Дхарма):
* `mechanic:dharma_wheel` — адаптация к типу урона, −50 % повторно.
  Файлы: `capabilities/dharma/DharmaWheel.java` + `events/DharmaWheelEvents.java`.
* `mechanic:sukunahikona_aura` — снаряды (стрелы, фаерболы гаста/ифрита) исчезают.
* `mechanic:space_hack` — открытие контейнеров под цельным блоком.
  Файлы: `events/SpaceHackEvents.java`.
* Размер (микро/макро/сдвиг) — `abilities/jutsus/AbstractSizeAbility.java` + `events/SizeEvents.java` +
  `capabilities/size/EntitySize.java` + `network/s2c/ClientboundSizePacket.java` +
  `mixin/client/LivingEntityRendererScaleMixin.java`.

Ветка 3 (Тенсейган):
* базовая стойка `tenseigan` — режим чакры: поглощение урона, сила, левитация, ходьба по воде/лаве.
  Файлы: `abilities/jutsus/TenseiganAbility.java` + `events/TenseiganEvents.java` +
  `events/TenseiganPassiveEvents.java`.
  **Оболочка-аура одна для всех режимов.** `client/renderer/ModeAura` — таблица «что надето →
  цвет/альфа/масштаб/пульс/emissive», `client/renderer/ModeAuraLayer` — сам рендер. Слой заменяет
  прежний `ChakraCloakLayer` и висит в `NarutoRenderEvents#addLayers`.
  Как он устроен (важно, если снова покажется «плоским»): рисуется **вся модель игрока**
  (`model.renderToBuffer`, вместе с волосами/курткой/рукавами/штанами скина) — иначе эти слои
  выглядывали из-под оболочки; раздувание небольшое и одинаковое по смыслу (1.035–1.050, а не 1.1,
  которое раздвигало конечности). Светящиеся режимы идут через
  `RenderType.energySwirl(narutoaddon:textures/entity/mode_aura.png, u, v)` — аддитивная плиточная
  шумовая текстура с прокруткой UV по игровому времени; текстура генерируется `tmp/make_mode_aura.py`
  и держит яркость ~117 средней, контраст мягкий (71–194: почти чёрный шум под аддитивным
  блендингом не виден, а слишком яркий «лавовый» забивает тело — обе крайности уже были).
  Рендер идёт тремя проходами: (1) сплошной emissive-лист `chakra_cloak.png`,
  который и красит тело целиком (альфы 0.22–0.42), (2) аддитивная плазма поверх — `alpha * 0.50`,
  (3) гало на 1.05 шире с `alpha * 0.25`.
  (3) гало на 1.05 шире с `alpha * 0.18`. Без первого прохода аура выглядит «мизирным переливанием»,
  а со слишком ярким вторым телом не видно — баланс держать здесь. Плащи дополнительно получают тонкий shimmer
  поверх листа `chakra_cloak.png`.
  **С шейдерами — отдельный безопасный путь** (21.11.2026). В обычном Minecraft всё работает, а
  Iris/Oculus/OptiFine ломают именно то, из чего сделана аура: `RenderType.energySwirl` — это
  кастомный core-shader, аддитивный блендинг на entity-слоях паки обрабатывают непредсказуемо, а
  слой ещё и рисуется в shadow-pass. Отсюда мерцание. `client/renderer/ShaderCompat` через рефлексию
  спрашивает `IrisApi#isShaderPackInUse` / `#isRenderingShadowPass` (fallback — `Config.isShaders()`
  у OptiFine), без compile-time зависимости. Если шейдерпак активен:
  * в shadow-pass `drawShell` сразу выходит — аура не отбрасывает тень;
  * вместо трёх проходов рисуются два обычных `entityTranslucentEmissive`/`entityTranslucent`:
    базовый лист и более широкое гало по `mode_aura.png`; плазма при этом статичная, но альфа
    по-прежнему пульсирует через `ModeAura#alphaAt`.
  Без шейдеров путь остаётся прежним, поэтому ванильный вид не меняется. Если появится ещё один
  загрузчик шейдеров — добавить его в `ShaderCompat#resolve`, а не размазывать проверки по рендеру.
  Порядок в `ModeAura#resolve` — от самой заметной оболочки к тихой: Врата (по числу открытых:
  янтарная → алая → багровая, пульс растёт), Совершенный плащ (золото), Плащ хвостатого (тёмно-красный),
  Шесть Путей (тёплый белый), Разделённый плащ, Молниевый режим (голубой, быстро пульсирует),
  Проклятая печать 2 и 1, Чакра-плащ, Режим Мудреца, Тенсейган. Новая аура = одна строка в `resolve`.
  Для этого поля `gateCount` и `sageMode` в `NinjaData` получили `@Sync(minTicks = 1)` (раньше клиент
  их не видел: комментарий обещал синк, аннотации не было).
  **Клоны носят то же, но по коду.** Оболочку на клоне нельзя вывести из капабилити: аддонное
  состояние (gateCount, открытые стойки) синкается только владельцу, поэтому зритель — и вообще любой
  клиент, если клон чужой — ничего не прочитает. Поэтому сервер штампует код в
  `ShadowCloneEntity#setAuraCode` (`ModeAura#codeOf`: 0 — ничего, 1..8 — врата, 9..18 — остальные
  стойки) при спавне (в конструкторе, чтобы клон не стоял «голым» первые 6 тиков) и на каждом
  аура-такте `CloneModes#shareAura`, а `client/renderer/entity/CloneModeAuraLayer` распаковывает его
  через `ModeAura#fromCode` и рисует тем же `ModeAuraLayer#drawShell`. Новая аура = строка в
  `codeOf`/`fromCode` + константа; партиклы глаз/огня остаются в `CloneModes#shareAura`. Слой
  добавлен в `ShadowCloneRenderer` рядом с бронёй и предметом в руке (внутри трансформаций
  `scale()`/`setupRotations`, поэтому чиби и медитирующий клон получают оболочку по размеру).
  **Аура других игроков — отдельный синк.** Из базовой `NinjaData` глобально (`syncGlobally`) идут
  только `ninjaModeEnabled` и `isInvisible`; `gateCount`, стойки и `isSageMode` живут в аддонном слое и
  приезжают по `AddonDataSync` **только владельцу**. Поэтому чужой режим на клиенте прочитать нечем, и
  до правки любой игрок выглядел «голым» для всех, кроме себя. Решение: `network/AuraBroadcast` каждые
  `INTERVAL_TICKS = 5` тиков сравнивает `ModeAura#codeOf` с последним отправленным и при изменении
  рассылает `ClientboundAuraCodePacket` (varint id + byte код) через
  `PacketHandler#sentToTrackingAndSelf`; `events/AuraSyncEvents` досылает код на
  `PlayerEvent.StartTracking` и в обе стороны на логине, `AuraBroadcast#forget` чистит на выходе.
  Клиент держит кэш `client/ClientAuraCodes` (по entityId, чистится на logout), а
  `ModeAuraLayer#resolveFor` берёт **свой** режим из капабилити, **чужой** — из кэша. Так что для новой
  ауры больше не нужно ничего, кроме строки в `codeOf`/`fromCode`: и игрок, и клон, и чужие глаза
  получают её автоматически.

  **Все техники и пассивки ветки требуют открытого глаза.** Гейт для техник — единый
  `TenseiganAbility.requireOpen(player, ninjaData, this)` первой строкой `handleCost` у всех 12 классов
  (`gravity_hook`, `gravity_well`, `telekinesis_loot`, `projectile_reflect`, `gravity_press`,
  `zero_gravity`, `orb_shot`, `orb_cocoon`, `golden_wheel`, `flesh_rupture`, `gravity_drill`,
  `otsutsuki_will`); сообщение — `jutsu.fail.tenseigan.required`. Стойки (`projectile_reflect`,
  `otsutsuki_will`) закрываются вместе с глазом в `TenseiganAbility#handleAbilityEnded`
  (список `BranchStances`, ленивый holder, чтобы не поймать цикл инициализации классов).
  **Снаряд-сфера одна на две ветки:** `entity/jutsuprojectile/ChakraOrbEntity` (синкаются радиус и
  стиль: 0 — чёрная сфера истины, 1 — бирюзовая тенсейгановская) + рендерер
  `client/renderer/entity/jutsuprojectile/ChakraOrbRenderer`, обе рисуются
  `TruthSeekerOrbModel.renderSphere`. Бросают его `OrbShotAbility` (стиль 1) и `GudodamaLaunchAbility`
  (стиль 0, урон 50+200·m², радиус 4, тратит орб сразу).
  **«Выстрел сферой» — канал с набором сфер.** Тап = 1 сфера, удержание = каждые 20 тиков из кольца
  втягивается ещё одна (до 6), на отпускании летит один общий шар: урон ×число сфер (до ×6), радиус
  ×(1 + 0.10·(n−1)), взрывов +(n−1), модель крупнее. Кокон — Shift той же группы. Важно: у канальной
  техники нет мгновенной формы, а клик по группе раньше уходил пакетом `ServerAbilityActivatePacket`
  (он умеет только INSTANT/TOGGLE) — поэтому тап молча ничего не делал. `ComboModifierMixin#sendTap`
  теперь для каналов шлёт `ServerAbilityChannelPacket` со статусом `MIN_ACTIVATE`; сервер отвечает
  `handleCost(-1)` + `performServer(-1)`, что и даёт выстрел одной сферой.
  **Сферы Тенсейгана — расходник.** Счётчик `tenseiganOrbs` (`@Sync`, 0..6, `TenseiganAbility.MAX_ORBS`)
  рисует `TenseiganOrbRenderer` (кольцо уменьшается, при 0 не рисуется, при закрытии глаза снова 6),
  реген 1 сфера / 100 тиков в `TenseiganEvents`. **Важно про синк:** `@Sync` на полях `NinjaData` не
  доезжает до клиента, потому что капабилити — это `AddonNinjaData`; всё клиентское идёт через
  `NinjaData#serializeSyncNBT`/`deserializeSyncNBT` (NBT-снимок раз в 10 тиков, `network/AddonDataSync`).
  Поэтому новое клиентское поле надо прописывать в оба метода — на этом и потерялись `tenseiganOrbs`
  (и кольцо не тратилось). «Выстрел сферой» — INSTANT (был каналом: клик по группе
  идёт пакетом `ServerAbilityActivatePacket`, который каналы игнорирует, поэтому выстрела не было):
  тратит 1 сферу, урон/радиус/взрывы растут от освоения, сферы нет — сообщение
  `jutsu.fail.tenseigan.no_orbs`. «Уклонение» Сенригана: комбо `132` (в моде три клавиши C/V/B, цифры
  4/5/6 недостижимы; `324` было багом).
* `mechanic:trajectory_distortion` — эндер-перлы и стрелы летят по прямой.
* `mechanic:infinite_jump` — бесконечный двойной прыжок.
* `mechanic:meteor_strike` — падение > 15 блоков → АоЕ, урон = высота × 2, без урона себе.
* `mechanic:truth_orbs` — сферы за спиной блокируют атаки сзади.
  Файлы: `events/TruthOrbEvents.java`.
  **Все четыре пассивки ветки требуют открытого глаза** (`TenseiganAbility.isActive`), а не только
  купленного узла: раньше проверялся лишь `SkillTree.hasUnlock`, из-за чего без стойки продолжали
  крутиться сферы (1 белая + 2 синих частицы за спиной каждые 5 тиков) и срабатывал «Удар метеорита»
  на обычном падении. Гейт добавлен в `TenseiganPassiveEvents` (trajectory/infinite_jump/meteor) и
  `TruthOrbEvents` (hurt).
  **Сферы истины рисуются как в Шести Путях, но бирюзовые и светящиеся:**
  `client/renderer/TenseiganOrbRenderer` повторяет раскладку `SixPathsOrbRenderer` (кольцо за спиной,
  медленный поворот, покачивание), только материал — `RenderType.entityTranslucentEmissive` с текстурой
  `assets/narutoaddon/textures/entity/tenseigan_orb.png` (мягкое радиальное свечение, генерируется
  `tmp/make_tenseigan_orb.py`), цвет вершин бирюзовый `(0.36, 1.0, 0.92)`, два прохода — тусклая
  внешняя оболочка и яркое ядро. Частицы-искры из `TruthOrbEvents#onPlayerTick` убраны (тик удалён),
  остался только всплеск `END_ROD` при закрытии урона сзади. `TruthSeekerOrbModel.renderSphere`
  получил перегрузку с цветом и альфой.

### Порталы «Врата» (dimension_step)

Переписанный `dimension_step` (`DimensionStepAbility`) использует порталы:
`DharmaCubeChunkGenerator` + `data/narutoaddon/dimension/dharma_cube.json`. Порталы ведут в
измерение-куб Дхармы.

### Грабли

* `Entity#getDimensions` масштабируется миксином `LivingEntityRendererScaleMixin` — клиентский масштаб
  синкается только владельцу через `ClientboundSizePacket`.
* `LivingEntityJumpingAccessor` используется вместо рефлексии для прыжка.
* Порталы — `DharmaCubeChunkGenerator` + `data/narutoaddon/dimension/dharma_cube.json`.
* `SewingEvents` (бывший `JouganExtraEvents`) — содержит код `SewingPocket`/`SewingLock`/`DimensionStep`.

## Пакет 17.11.2026: объединения техник, спарринг, плащи

* **Тап/удержание вместо двух комбо.** `ComboGroup` теперь держит три «одна идея — две формы»:
  `13` → `water_bullet` (тап) / `water_breath` (удержание); `3211` → `mokuton_growth` / `wood_breath`;
  `2311` → `ore_excavation` / `ore_vein_mining`. Записи этих шести из `ComboLayout` удалены (база группы
  их заменяет), сами `defaultCombo()` в классах остались как безвредный fallback. При добавлении такой
  пары помни: база группы не должна совпадать с другой строкой `ComboLayout`, иначе `validate()` ругнётся.
* **`Ability.HoldRelease`** — маркер для удержание-руки, которая включается **на отпускании**, а не в начале
  удержания (сейчас это `OreVeinMiningAbility`). `ComboModifierMixin` в `START` только запоминает такую руку,
  в `STOP` шлёт `ServerAbilityActivatePacket`, а `MIN_ACTIVATE` сбрасывает «заряженную» руку, чтобы короткий
  тап не кастовал и клик, и стойку.
* **Новое требование `ComboGroup.EIGHT_GATES`** (`eight_gates`, как `SAGE_MODE`, не тоггл): «режим открыт» =
  `INinjaData#getGateCount() > 0`. На нём висят `gate_elephant`/`gate_peacock`/`gate_tiger` — в меню J они
  скрыты, пока врата не открыты. Серверный отказ у них и раньше был свой (`jutsu.fail.gate_*.gates`),
  `CastGate` про требования `ComboGroup` не знает — это только видимость меню.
* **`SukunahikonaEvents` гейтится `DharmaEyeAbility.isActive`.** Пассивка `mechanic:sukunahikona_aura`
  раньше съедала любые стрелы/фаерболы в 8 блоках постоянно, из-за чего «в меня не попадают стрелы, даже
  когда ничего не активно». Правило ветки: пассивки работают только при открытом глазе (так же сделаны
  пассивки Тенсейгана).
* **Аудит «мигающих» эффектов по всем техникам, не только по плащам.** Правило: длительный бафф стойки —
  длительность 200–400 тиков, обновление раз в 10 тиков, `ambient = false`, `showIcon` по смыслу. Переведены
  `CurseSealOne/Two` (ambient → видимые), `DividedCloak` (включая баффы союзников), `SageMode.applyPerks`
  (вызов раз в 10 тиков), `EightGates.maintain` (`keepEffect`: применяет эффект, когда его нет, когда
  изменился уровень врат или осталось ≤20 тиков), `DrunkenFist` (CONFUSION 200/10), `Kamae` (40/10, с иконкой),
  `BodyAdaptation` (100/10, без иконок), `HidanScythe` (200/10), тренировочные грузы (DIG_SPEED 200/10),
  `TenseiganEvents` (DAMAGE_BOOST 200/10). `SealBreak` — разовый INSTANT-бафф на 8 с, обновлять нечего.
* **Спарринг с клоном — стойка (TOGGLE), не канал.** Партнёр ловится в `canStartToggle` (сообщение
  `jutsu.fail.sparring.noclone` до включения), затем каждый тик `handleCost` платит upkeep и следит, что клон
  ещё здесь: если пропал — `return false`, и стойка снимается своим же циклом. `performServer` раз в 10 тиков ставит клону `setTarget(кастор)`,
  `ShadowCloneEvents#onAttackOwnClone` **не** убивает своего клона (иначе первый удар заканчивал тренировку);
  `SummonMedicineEvents#keepSparringPartnerAlive` отменяет урон по клону, восстанавливает HP и раз в секунду
  платит кастору опыт: `CloneSparringAbility.experienceFor` = 1…5 по освоению (+ до 1 случайного). Урон
  самого клона по кастору по-прежнему режется до 1 (`dampenSparringBlow`). `handleAbilityEnded` снимает
  метку, `setTarget(null)` и `setLastHurtByMob(null)` — после выключения клон снова дружелюбен.
* **Меню J: `[+]` и клик по строке комбо-группы.** Строка группы названа клик-рукой, а работающая стойка
  может быть удержание-рукой (живая кирка — удержание строки рудокопа). Поэтому `JutsuScreen.menuTarget`
  выбирает руку, которой управляет меню: сначала сама клик-рука, если она `isMenuControllable`, иначе
  первая управляемая из hold/shift. Через него идут `isControllable`, `isDisabled`, правый клик и `activate`,
  а `isActive` проверяет **все** руки группы — иначе маркер не появлялся.
* **Воздушное дыхание: 5× не силой одного толчка, а частотой.** `PUSH_INTERVAL` 10 → 2 тика при прежних
  0.35…0.8 за пульс: за секунду выходит в пять раз больше импульса, но каждый остаётся лёгким, поэтому
  моба именно «сдувает» потоком, а не швыряет одним телепортом. Чтобы мир не чистился в пять раз быстрее,
  в `AbstractBreathAbility` добавлен отдельный `blockInterval()` (по умолчанию = `affectInterval`), у ветра
  он 20 тиков.
* **Водяной клон: 20 HP.** `MAX_HEALTH.setBaseValue(20.0)` + `setHealth(20.0f)` в `WaterCloneAbility`
  (тип сущности по умолчанию даёт 1 HP боевому клону; вода наследует не это, а обычное тело).
* **Плащи: эффекты по образцу плаща чакры.** И хвостатый, и совершенный плащ раньше перекладывали
  ambient-эффекты **каждый тик** (HUD «0:02/0:20», мигание, пакет на тик). Теперь `EFFECT_DURATION = 400`,
  `EFFECT_REFRESH = 10`, `ambient = false`, иконка видима (`MobEffectInstance(effect, duration, amp, false,
  false, true)`). `TailedCloakAbility.clear(player)` добавлен и вызывается из `clearLostStances`, чтобы
  эффекты/броня не оставались после смерти/релога.
* **Разделённый плащ: союзники получают ауру и ускоренную регенерацию чакры** (21.11.2026).
  Раньше `feedChakra` умел только `Player`, а свой клон — самый частый союзник рядом — оставался со
  своим пулом (`ShadowCloneEntity`, теги `narutomod:clone_chakra`/`clone_max_chakra`). Добавлен
  `ShadowCloneEntity#addCloneChakra` (наливает с учётом максимума и возвращает, сколько влезло), и
  кастер платит ровно эту величину. Пул игрока по-прежнему ограничен его
  `getMaxChakra - getChakra`, поэтому полный союзник просто не пьёт.
  * **Видимая аура на союзниках.** Аура стойки живёт на владельце, поэтому у друга рядом её не было.
    Плащ ставит на игрока-союзника метку `SHARED_AURA_TAG` (`narutomod:divided_cloak_aura_until`,
    обновляется каждые `EFFECT_REFRESH` тиков), а `AuraBroadcast#codeOf` отдаёт `ModeAura.DIVIDED_CLOAK`,
    если у союзника **нет своей** ауры. Это только вид: стойки у него нет.
  * **Ускоренная регенерация.** `NinjaData#applySharedChakraRegen(perSecond, ticks)` кладёт заёмный
    бонус в `sharedChakraRegen`/`sharedChakraRegenTicks`; `creditBonusRegen` прибавляет его к
    `chakraRegen` (единицы — в секунду, как у свитков). Плащ обновляет заём
    каждые 10 тиков с запасом 40 тиков, так что союзник, вышедший из радиуса, перестаёт получать
    регенерацию через 2 секунды сам. Значения `REGEN_SHARE_MIN 15 → REGEN_SHARE_MAX 45` в секунду —
    против базовой ~1/с это и есть «сильно быстрее». Перелив `CHAKRA_SHARE 1–3/с` из пула кастера
    остался как вкусовая добавка.
  * **+100 к запасу чакры.** `NinjaData#applySharedChakraCapacity(amount, ticks)` держит
    `sharedChakraCapacity`/`sharedChakraCapacityTicks`; `getMaxChakra()` прибавляет заём, а
    `BaseNinjaDataCapacityMixin` вкладывает его в базовый максимум, который видит и HUD союзника.
    Таймеры обоих займов тикают в `updateAddonLayer` (не в `creditBonusRegen`, иначе врата/режим
    ниндзя замораживали бы истечение). Когда заём истекает, текущая чакра ужимается до обычного
    максимума — это нормальное поведение временного потолка.
  * **Радиус** — `SHARE_RANGE_MIN 15 → SHARE_RANGE_MAX 30` (было 6→8): плащ накрывает целое поле боя,
    а не только соседа. Значения в секунду/блоках в описании техники обновлены.
* **Урон «хвостов» растёт по плащам:** плащ чакры 3→6 (по освоению), хвостатый 8→16, совершенный 12→24,
  причём `PerfectCloakAbility#armDamage` добивает обычного `Enemy` с `maxHealth <= 40` одним ударом
  (`maxHealth + 1`).
* **Огненное дыхание теперь поджигает** (`setSecondsOnFire(4)`) всё, кроме `fireImmune`; мокрая цель
  сначала сушится и не загорается. Это смена дизайна: раньше джавадок прямо запрещал поджог.
* **Дождь клинков** — теперь **канал**: тап роняет один залп, удержание роняет залпы каждые 10 тиков,
  пока хватает чакры (`TAP_COST 100`, `PER_TICK 2.0` — в 4 раза дороже первого наброска: прежние
  10 чакры/с позволяли держать дождь бесконечно). Диск **всегда центрирован на касторе**, взгляд не
  участвует; точки берутся равномерно (`radius = spread * sqrt(random)`). С освоением растёт и радиус
  (`SPREAD_MIN 5 → SPREAD_MAX 11`), и число клинков (тап `15…42`, залп `6…18`). Клинки живут 10 с
  (`ShurikenEntity.RAIN_LIFETIME = 200`) — и в полёте, и в земле; `markTechniqueBlade()` + `canHitEntity`
  не дают им ранить владельца. Освоение капает за залп.
* **Живая кирка гаснет без кирки в руке** — проверка в `handleCost` (возврат `false`), а не
  `ToggleState.deactivate` из `performServer`: удаление из набора, который сейчас обходит цикл тика
  (особенно базовый `forEach` по живому `HashSet`), — прямой путь к `ConcurrentModificationException`.
* **Костяные пули** платят освоение за каждый выпущенный шип (`SHARD_CREDIT = 0.1`, ~10 шипов = 1 каст),
  а не только за попадание.
  * **Урон потока: каждый шип обязан обнулять `invulnerableTime`.** Поток стреляет чаще, чем ванильный
    кулдаун урона (20 тиков), и с открытым `if (invulnerableTime > 10)` все шипы после первого в окне
    молча отбрасывались — в цель проходил примерно 1 из 5. Поэтому в `fireShard` перед `hurt` стоит
    `target.invulnerableTime = 0` (тот же приём, что у Чибаку и Шестидесяти четырёх ладоней).
  * **Источник урона должен нести кастера.** Раньше был `damageSources().magic()` — без `getEntity()`,
    поэтому `ModeDamageEvents`/`ModePowerEvents` не находили атакующего и режимы не усиливали поток
    (жалоба «даже под режимами»). Теперь `shardSource` собирает `DamageSource` того же типа `magic`,
    но с `causingEntity = игрок` (direct = null, чтобы щит не считал шип ближним ударом).
* **Удалён «Внутренний удар»**: класс, регистрация, `ComboLayout` (`2112`), узел `taijutsu_inner_strike`,
  восстановление ИИ моба в `KenjutsuTaijutsuEvents` и строки в обоих `lang`.
* **Проклятая печать, стадия 2** больше не форсит `flying = true` каждый тик: даёт только `mayfly`
  (как `SenriganFlightAbility`), взлёт/посадка — клиентский двойной прыжок и Shift.

## Пакет 17.11.2026 (2): свитки техник и частота стат-свитков

* **Новый предмет `narutoaddon:technique_scroll`** (`item/TrainingScrollItem`) — **один** предмет на все
  техники, id лежит в NBT (`technique`). Модель `models/item/technique_scroll.json` (текстура
  `narutoaddon:items/scroll`), в креативе — вкладка материалов.
  * Изученная техника → **+2 % освоения** (`Mastery.addPercent` — инверсия кривой через
    `Mastery.castsForLevel`, добавляет нужное число кастов; потолок 0.999).
  * Освоена на 100 % (`>= 0.995`) или освоение выключено → **+40 опыта**.
  * Не изучена → **единоразовая скидка 15 %** на её узел: `SkillData.scrollDiscounts` (ключ — unlock-ключ
    узла, например `ability:blade_rain`), `SkillData.cost(Skill)` — единая цена для сервера
    (`ServerUnlockSkillPacket`) и клиента (`SkillTreeScreen.costOf`, ярлык цены теперь считается на кадр, а
    не из статического `NODE_COST`). Повторное применение **не тратит** свиток и пишет «Изучите технику:
    скидка уже применена».
  * Скидки синкаются (`SkillDataSyncTracker`: count + utf key + float) и сохраняются в NBT
    (`NinjaData.SCROLL_DISCOUNTS_TAG = "scrollDiscounts"`), входят в `equals/hashCode` и `reset`.
  * Пул случайных техник для лута — только способности, у которых есть узел дерева
    (`Skill.all()` → `ability:<path>`), кэшируется; пустой кэш пересобирается.
* **Лут.** В `AddLootModifier.doApply` при выпадении `narutoaddon:technique_scroll` техника выбирается
  случайно (`TrainingScrollItem.randomScroll`), а не задаётся в JSON. Новый модификатор
  `data/narutoaddon/loot_modifiers/scrolls_training.json` (зарегистрирован в
  `data/forge/loot_modifiers/global_loot_modifiers.json`) сыплет в обычных данжах: техсвиток (вес 30) и
  стат-свитки (чакра/стамина/реген/живучесть/сила, веса 4–6), шанс 0.45 на сундук. Заодно в `goods.json`
  подняты веса стат-свитков (2→6, 1→4) и добавлен техсвиток.

### Стат-свитки: случайный размер и редкость реген-свитков

* `StatScrollItem` **больше не несёт выпавший бонус в NBT**: `AddLootModifier` создаёт обычный стек
  (`createRolled()` без тега), а бонус роллится при чтении. Поэтому копии одного стата складываются
  в одну стопку до **16**. Старые стеки с тегом `bonus` продолжают использовать сохранённое значение
  и в новую стопку не сольются, пока их не прочитать/не подвигать. Диапазоны (`Stat.min/max`):
  чакра/стамина/живучесть **+1…+7**, сила **+1…+3**, регенерация чакры/стамины **+0.1…0.25**
  (было фиксировано `+0.5` — слишком сильный бафф).
* Имя нового стека — без бонуса («Свиток чакры»), тултип показывает диапазон `+1…+7`; у старых
  NBT-стеков имя с бонусом.
* `JutsuScrollItem` (обучающие свитки техник) тоже поднят до **16**; `technique_scroll` уже был 16.
  `scroll_workbench` остался `stacksTo(1)` как утилита.
* Веса в луте: в `scrolls_training.json` регены опущены до 1, обычные подняты (чакра/стамина/живучесть 8,
  сила 5); в `goods.json` — регены 1, обычные 8/8/8/5. Техсвиток остался 30/10.

### Посадка структур (`StructureSite`) — три итерации

* Исходно все три структуры (`ruined_training_grounds`, `abandoned_outpost`, `sacred_tree`) брали Y из
  `Structure#getLowestY(context, 16, 16)` — это **минимум** поверхности на 16×16, да ещё и меньше самого
  пятна постройки. На склоне якорь оказывался у подошвы, и холм накрывал постройку.
* Вторая версия: `world/StructureSite#find` сэмплировал всё пятно (9×9 точек, `MOTION_BLOCKING_NO_LEAVES`)
  и брал **p90** якорем, отбрасывая места с разбросом p90−p10 больше допуска. Это убрало «в горе», но дало
  два новых дефекта: (1) якорь по высокой стороне — корни дерева висели над землёй/водой; (2) отсев по
  разбросу p90−p10 на пятне радиусом 15 (31 блок, 80 % выборки = ~25 блоков) убивал почти всех кандидатов
  в холмистой местности — игрок находил только священное дерево (у него радиус 9, пятно вдвое меньше).
* **Текущая версия** (правильная): якорь — медиана поверхности под 3×3 патчем в **центре** пятна
  (`anchorHeight`), а отсев — по отклонению каждой сэмплированной точки от этого якоря
  (`maxDeviation`), а не по разбросу. Это ровно то, что нужно постройке: пол на земле под собой, а уклон
  внутри пятна в пределах ±5–6 блоков (его всё равно срезает `clearAndFloor`/`prepareClearing`). Ровный
  склон 1:8 больше не отвергается, обрыв/гора — да.
* `find` возвращает `topBlockY + 1` (первый свободный блок над землёй) — база постройки: пол
  `groundY - 1` = верхний блок земли, воздух/ствол с `groundY`. Никаких `SITE_SINK` больше нет.
* **Почему платформа всё равно висела (важно).** `terrain_adaptation: beard_thin` во время генерации
  шума **срезает** рельеф вокруг постройки до `minY` её bounding box (у дерева это `groundY - 4`).
  То есть якорь считался по высоте БЕЗ бороды, а реальная земля после генерации оказывалась на 2–4 блока
  ниже — под платформой оставалась пустота. Лечение: `fillBelow` в обоих piece-классах — от пола вниз
  добиваем воздух (дерево — земля, руины — булыжник) до первого неразрушаемого блока (до 16 блоков).
  Проверено по файлам мира (`run/saves/.../region/*.mca`): в колонке ствола было `63:grass, 64:grass,
  65:air, 66:dirt, 67:dirt, 68:log` — теперь 65 заполняется.
* **Данжи не генерировались вообще из-за тега биомов.** В `has_structure/naruto_dungeons.json` стоял
  `#minecraft:is_plains`, которого в 1.20.1 **не существует** (есть только `is_forest/is_taiga/is_savanna/
  is_jungle/is_badlands/is_hill/is_mountain/is_overworld/...`). Тег падал целиком:
  `Couldn't load tag [#minecraft:is_plains ...] as it is missing following references`, а затем
  `Not all defined tags for registry ... biome are present in data pack: narutoaddon:has_structure/naruto_dungeons`
  — структура с пустым набором биомов не ставится никогда. Заменено на явные `minecraft:plains`,
  `sunflower_plains`, `meadow`, `cherry_grove` + `#minecraft:is_mountain`. **Урок: после правки тегов
  смотреть `run/logs/latest.log` на `Couldn't load tag` и `Not all defined tags`.**
* Пороги: данжи `radius 15` (аутпост 11), `maxDeviation 6` (пол очищается на 8 блоков вверх);
  священное дерево `radius 9`, `maxDeviation 5` (расчистка 5 блоков). Разные значения — потому что
  `prepareClearing` дерева делает яму меньше, чем `clearAndFloor` руин.
* **Посадка в землю: `SITE_SINK = 0`.** Замер по файлам мира показал, что пол руин стоит примерно на
  уровне рельефа, а «висит» он был не из-за высоты, а из-за пустоты под платформой (см. ниже). Любой
  сдвиг базы вниз делает хуже — постройка уходит в яму, а сверху всё равно провал.
* **`fillBelow` не работал — проверял блок, который сам же только что поставил.** И дерево, и руины
  вызывали засыпку начиная с `groundY - 2`, где уже лежит наш собственный слой (трава/земля или
  булыжник), условие «не воздух и не заменяемо» срабатывало сразу и функция выходила. Отсюда ровные
  тонкие платформы, висящие над землёй. Теперь засыпка начинается с `groundY - 3` (ниже своего пола).
* **`terrain_adaptation` у всех трёх структур переведён с `beard_thin` на `none`.** Борода сама режет
  и досыпает рельеф вокруг постройки, из-за чего получались ямы вокруг руин и «терраса» под деревом.
  Всё выравнивание делают сами piece-классы (расчистка + засыпка), а уклон участка уже ограничен
  `maxDeviation`. Именно поэтому постройка то тонула, то висела в зависимости от места.
* **Стеклянные панели, поставленные кодом, выглядят как столбик.** `GLASS_PANE.defaultBlockState()`
  через `setBlock(..., 2)` не получает обновлений соседей, поэтому все `NORTH/EAST/SOUTH/WEST` = false и
  панель рисуется крестом/столбом в середине блока — это и было «багнутое стекло» на скриншотах.
  В аутпосте окна теперь из `Blocks.GLASS` (полный блок), у которого нет состояний вовсе. Если когда-то
  понадобятся именно панели — ставить их с явными `PaneBlock.NORTH/EAST/...` или через
  `level.setBlock(pos, state, 3)`, чтобы блоки пересчитали соединения.
* **Аутпост переделан** (`NarutoDungeonPiece#buildOutpost`): каменный цоколь на блок шире стен, стены
  из еловых досок с дубовыми столбами (по углам и каждые 3 блока), окна в 2 блока, дверь + крыльцо с
  фонарями на заборах, вальмовая крыша из ступеней тёмного дуба с выносом на блок, дымовая труба от
  очага (`CAMPFIRE`) сквозь крышу, внутрянка (книжные полки, верстак, бочки с лутом, сундук, цветок) и
  пара бочек/сена во дворе. Бочки больше не пустые: `barrel(...)` ставит `BarrelBlockEntity#setLootTable`
  на новую таблицу `narutoaddon:chests/outpost_barrel` (припасы, а не оружие).
* **Частота данжей:** `spacing` 14 → **26**, `separation` 6 → **10** (в новой игре их было по 3 в зоне
  видимости; при 26 это примерно как деревни). Священное дерево осталось 32/12.
* **Второй проход по внешнему виду (от другой модели, проверено и собрано):**
  `NarutoDungeonPiece` вырос с 496 до 1161 строки. Полигон теперь: центральный ринг со следами взрыва,
  парадная арка входа, трибуны с частично обрушенным навесом, стена-мишень для кунаев, столбы ловкости,
  манекены (один сбит с поста), заваленные колонны, сводчатая ниша с сундуком. Аутпост: двор радиусом 10
  с дорожками, забор по периметру, контрфорсы у цоколя, коробель под свесом, ставни, крыльцо с навесом,
  висячие фонари, обжитой двор. Дерево: тропинка от края поляны к корням, больше мха/подзола/азалии,
  развилка ствола, крупнее крона. Все `RADIUS/HEIGHT/DEPTH` и логика посадки (`StructureSite`,
  `fillBelow`) сохранены как были; `clearAndFloor`/`fillBelow` не тронуты по смыслу.
* Частота: `naruto_dungeons` — `spacing 14`, `separation 6` (было 26/10), `sacred_tree` — 32/12.
* `beard_thin` досыпает основание под низкой стороной пятна.

### Шесть новых площадок (`world/*Structure`, `world/*Piece`)

Добавлены 6 самостоятельных структур (у каждой свой `StructureType`, `StructurePieceType`,
JSON структуры/набора/тега биомов и лут-таблица). Регистрация — в `NarutoWorldGen`:
`INARI_SHRINE_*`, `SWORDSMITH_FORGE_*`, `ANBU_CAMP_*`, `RAMEN_STAND_*`, `NAKA_SHRINE_*`,
`SAMURAI_DOJO_*`.

| id | биомы (тег `has_structure/<id>`) | spacing/separation | RADIUS/HEIGHT/DEPTH | лут |
| --- | --- | --- | --- | --- |
| `inari_shrine` | `#is_forest`, `cherry_grove`, `bamboo_jungle` | 110 / 45 | 14 / 10 / 4 | `chests/inari_shrine` |
| `swordsmith_forge` | `#is_mountain`, `#is_taiga`, `stony_shore`, `windswept_hills` | 170 / 70 | 10 / 9 / 4 | `chests/swordsmith_forge` |
| `anbu_camp` | `#is_forest`, `#is_taiga`, `#is_jungle`, `dark_forest` | 115 / 48 | 12 / 7 / 4 | `chests/anbu_camp` |
| `ramen_stand` | `plains`, `sunflower_plains`, `meadow`, `#is_forest` | 140 / 58 | 8 / 7 / 4 | `chests/ramen_stand` |
| `naka_shrine` | `cherry_grove`, `#is_forest`, `dark_forest` | 270 / 110 | 13 / 10 / **16** | `chests/naka_shrine` |
| `samurai_dojo` | `snowy_plains`, `ice_spikes`, `#is_taiga`, `#is_mountain` | 195 / 80 | 16 / 12 / 4 | `chests/samurai_dojo` |

* Все шесть используют `terrain_adaptation: none` и ту же посадку, что старые структуры
  (`StructureSite.find` + `fillBelow`), поэтому правила «ничего не висит и не тонет» действуют и здесь.
* У `naka_shrine` `DEPTH = 16`: под домом выкапывается подземный зал с лестницей и алтарём.
* Все id добавлены в тег `narutoaddon:treasure_maps`, значит карты сокровищ могут вести и к ним.
* Быстрая проверка в игре — `/locate structure narutoaddon:<id>`.
* Грабли из этого захода: модель написала `narutomod:smoke_bomb`, хотя дымовая бомба — предмет аддона
  (`narutoaddon:smoke_bomb`). Валидатор `tmp/validate_sites.py` сверяет id предметов в лут-таблицах с
  реальными регистрациями, а id биомов/тегов — с клиентским jar 1.20.1. Гонять его после каждой правки.

### Соединения блоков в структурах (заборы, стены, панели) — `FenceLine`

* Первая попытка (флаг 3) **не работала**: структуры пишут в `WorldGenRegion#setBlock`, который
  **игнорирует аргумент flags** — ни с 2, ни с 3 соседние формы не пересчитываются, каскада нет.
  Поэтому заборы и оставались столбиками, хотя рядом стояли другие заборы и камни.
* Правильное лечение — задавать соединения **в состоянии блока**. Для этого добавлен
  `world/FenceLine.java`: в него объявляют ячейки `rail(x, z)` (забор) и `anchor(x, z)` (сплошной
  столб, к которому забор примыкает как к стене), а `state(base, x, z)` возвращает готовый
  `BlockState` со всеми четырьмя `NORTH/SOUTH/EAST/WEST`. Раскладка строится из геометрии постройки,
  поэтому линия сходится и на границе чанков, где соседний чанк ещё не записан.
* Где применено: забор вокруг двора аутпоста (`NarutoDungeonPiece#buildOutpostYard` — вид ячейки
  выбирается ДО установки, в массив `kind`, поэтому «заросший» вид сохранён), ограда святилища
  Инари (`buildPerimeterFence`), перила веранды хайдэна и заборы лавки «Рамен» (табличные столбы и
  коновязь).
* Вертикальные колонны забора (стойки палаток АНБУ, столбы фонарей в додзё) соединять не нужно —
  у `FenceBlock` нет свойств UP/DOWN, они и так выглядят нормально.
* `*_WALL`, `IRON_BARS` и `GLASS_PANE` в структурах лучше не использовать вообще: у них та же
  проблема, а `FenceLine` рассчитан на заборы. Окна — `Blocks.GLASS`.

### Правки по замечаниям игрока

* **Лавка «Рамен»**: все четыре «стула» из ступеней были развёрнуты на 180°. У `StairBlock.FACING`
  указывает на **высокую** сторону (спинку), поэтому стойки у прилавка теперь `SOUTH`, стулья у стола —
  `NORTH` (северный) и `SOUTH` (южный), то есть спинками наружу, лицом к столу.
* **Додзё**: двустворчатая дверь собрана с зеркальными петлями (`HINGE` = `LEFT` для западной створки,
  `RIGHT` для восточной) — с одинаковыми петлями пара выглядела как две одинаковые двери и «съезжала».
  Хелпер `door(...)` в `SamuraiDojoPiece` теперь принимает `DoorHingeSide`.
* **Лут додзё**: `minecraft:iron_sword` заменён на мод-катану `narutomod:katana` (вес 6); алмазный меч
  остался редкой наградой.

### Лут структур: задействованы неиспользуемые предметы

Аудит (`tmp/loot_audit.py`) сравнил все зарегистрированные предметы аддона и базы с тем, что уже
встречается в лут-таблицах/модификаторах. По итогу в таблицы шести площадок добавлено (сверено
`tmp/validate_sites.py` — id существуют):

| Таблица | Что добавлено |
| --- | --- |
| `anbu_camp` | маски АНБУ **green / yellow / mist** (red и blue были заняты), `fabric_reinforced`, `fabric_reinforced_green/black`, `armor_plate_green`, `chakra_compass`, `poisoned_needles`, `scroll_workbench`, `minato_kunai` (вес 1) |
| `swordsmith_forge` | `explosive_kunai`, `chakra_battery`, `scroll_workbench`, `kabutowari` (вес 1 — «незаконченный шедевр на верстаке») |
| `ramen_stand` | рамен стал основой: веса `ramen` 14 (1–3 шт.), `ramen_pork` 9, `ramen_miso` 8, `ramen_seafood` 8; добавлен редкий диск `lonely_march` (вес 1) |
| `naka_shrine` | `toneri_scarf` (вес 1), `chakra_battery` |
| `samurai_dojo` | пилюли Акимичи `spinach_pill` / `curry_pill` / `chili_pill`, `explosive_kunai`, `nuibari` (вес 1) |
| `inari_shrine` | больше подношений: `onigiri`, `dango`, `sake` |

* Не задействованы осознанно: `model_test` (отладочный), `scroll_` (артефакт имени), `bone_blade` /
  `bone_multitool` (выращиваются техникой Кагуи, не должны валяться в сундуках), и семь легендарных
  клинков (`samehada`, `kubikiribocho`, `hiramekarei`, `kiba`, `shibuki`, `hidan_scythe`, `asura_missile`) —
  они пока добываются крафтом/техниками; если захочется, их можно добавить ультра-редким дропом.

### Правила лута: что НЕ должно выпадать в сундуках

Зафиксировано игроком (проверять при любой правке лут-таблиц):

* `narutoaddon:minato_kunai` — **только крафт**, из сундуков убран.
* `narutoaddon:kabutowari` — **только крафт**, убран; в кузне вместо него обычная катана `narutomod:katana`.
* `narutoaddon:toneri_scarf` — **только дроп с боссов** (варден, визер): добавлен в
  `loot_modifiers/scrolls_boss_warden.json` и `scrolls_boss_wither.json` (вес 1), из сундуков удалён.
* `narutoaddon:nuibari` — из сундуков убран (только крафт).
* Остальные легендарные клинки (`samehada`, `kubikiribocho`, `hiramekarei`, `kiba`, `shibuki`,
  `hidan_scythe`, `asura_missile`) в лут не попадают вообще; `bone_blade`/`bone_multitool` —
  тоже (выращиваются техникой Кагуи).

Проверка после правок: `Select-String -Path ...\loot_tables\chests\*.json -Pattern 'minato_kunai|kabutowari|toneri_scarf|nuibari'`
должен быть пустым, плюс `tmp/validate_sites.py` на валидность id.

### Маски АНБУ: отдельный пул, не больше одной на лагерь

Маски лежали в основном пуле (4–7 прокруток), поэтому в одном лагере выпадало по три штуки.
Теперь они в **отдельном пуле с одной прокруткой**: `minecraft:empty` вес 60, пять цветов
(green / yellow / mist / red / blue) по весу 1. Итог — не больше одной маски на сундук, шанс ~8 %.
Если понадобится ещё реже, поднимать вес `empty`, а не трогать предметы.

### Петли дверей: `HINGE=RIGHT` — это петля с ЗАПАДНОЙ стороны (для `FACING=SOUTH`)

Выведено из `DoorBlock#getShape`: при `FACING=SOUTH`, `OPEN`, `HINGE=RIGHT` открытая створка занимает
`EAST_AABB = box(0,0,0,3,16,16)`, то есть стоит по **западному** краю блока — значит петля западная.
Поэтому для двустворчатой двери в южной стене:

* западная створка (`cx - 1`) → `HINGE = RIGHT`,
* восточная створка (`cx`) → `HINGE = LEFT`.

Первая версия была наоборот, и обе створки распахивались к центру проёма. При правке дверей в других
структурах это же правило: `HINGE` — не «сторона, где ручка», а сторона петли через `RIGHT`/`LEFT`.

### Свитки в своих данжах: отдельный лут-модификатор `site_scrolls`

Ванильный `scrolls_training` нацелен только на ванильные сундуки (`minecraft:chests/*`) и даёт
45 % с одной прокруткой. Для собственных структур добавлен
`data/narutoaddon/loot_modifiers/site_scrolls.json` (зарегистрирован в
`data/forge/loot_modifiers/global_loot_modifiers.json`):

* условия — `forge:loot_table_id` для всех девяти своих таблиц: `chests/dungeon`,
  `chests/outpost_barrel`, `chests/sacred_tree`, `chests/inari_shrine`, `chests/swordsmith_forge`,
  `chests/anbu_camp`, `chests/ramen_stand`, `chests/naka_shrine`, `chests/samurai_dojo`;
* шанс **0.85** (с бонусом удачи), прокруток **1–2** — то есть почти каждый сундук даёт свиток,
  иногда два;
* веса: `technique_scroll` 10 (свиток скидки — модификатор сам подставляет технику через
  `TrainingScrollItem.randomScroll`), `scroll_chakra`/`scroll_stamina`/`scroll_vitality` по 7,
  `scroll_strength` 5, регены по 1. Итого ~26 % на свиток скидки и ~74 % на стат-свиток.

Важно: свитки **нельзя** просто положить в JSON структуры — `technique_scroll` без NBT бесполезен, а
стат-свиток должен получить ролл бонуса. Всё это делает `AddLootModifier` (через `createRolled` и
`randomScroll`), поэтому добавление идёт модификатором, а не записью в таблице.

### Стат-свитки: предел по характеристике, дальше — опыт

`StatScrollItem.Stat` получил поле `cap` (суммарный бонус, который принимает характеристика).
При чтении считается `room = cap - current`:

* `room > 0` — начисляется `min(amount, room)`, то есть последний свиток может дать меньше своего
  ролла (и в сообщении показывается именно фактическая прибавка);
* `room <= 0` — свиток всё равно тратится, но вместо бонуса даёт опыт
  `15 + round(amount * 15)` через `Player#giveExperiencePoints` (крупный свиток платит больше:
  +1 → 30 опыта, +7 → 120, реген +0.2 → 18) и пишет сообщение `naruto.stat_scroll.capped`.

Пределы (менять только здесь, в `Stat.cap`):

| Характеристика | Предел | Сколько свитков (~+4 в среднем) |
| --- | --- | --- |
| чакра | **+50** | ~12 |
| стамина | **+100** | ~25 |
| живучесть (макс. HP) | **+40** | ~10 |
| сила (урон) | **+10** | ~5 (сила роллится +1…+3) |
| регенерация чакры | **+1.0** | ~5 |
| регенерация стамины | **+2.0** | ~10 |

В подсказке предмета теперь есть строка «Предел: +50 максимум чакры» (`naruto.stat_scroll.cap`),
а сообщение об упоре на предел — `naruto.stat_scroll.capped` (ключи в обоих lang-файлах).

### Переполнение стат-свитка: растущий опыт (сложный процент)

Сначала начислялся фиксированный опыт (`15 + ролл×15`), теперь он **растёт с каждым применением**:
`xp = round(base * 1.1^paid)`, где `paid` — сколько раз этот стат уже оплачивался опытом, а
`base = 15 + ролл×15` (для свитка +1 → 30, +5 → 90, +7 → 120, регенерация +0.2 → 18).

* ряд для базовых 30: **30, 33, 36, 40, 44, 48, 53, 59, 65, 71…** (каждое следующее на 10 % больше);
* счётчик ведётся **по каждому стату отдельно** (чакра, стамина, живучесть, сила, реген чакры,
  реген стамины) и хранится в `Player#getPersistentData()` под ключом `narutoaddon_stat_scrolls`,
  то есть переживает смерть и перезаход;
* **жёсткий лимит — 100 000 опыта за одно применение** (`CAPPED_MAX_EXPERIENCE`), чтобы длинная серия
  не переполнила `giveExperiencePoints(int)`.

Пределы характеристик (обновлено по просьбе игрока):

| Характеристика | Предел |
| --- | --- |
| чакра | +100 |
| стамина | +150 |
| живучесть (макс. HP) | +40 |
| сила (урон) | +5 |
| регенерация чакры | +3.0 |
| регенерация стамины | +6.0 |

### Опыт за переполнение стат-свитка: затухающая кривая + потолок 5 000

Чистый сложный процент (+10 % каждый раз) оказался слишком щедрым: 54 свитка давали гору опыта.
Теперь множитель считается по формуле

```
multiplier(n) = ((25 + n) / 25) ^ 2.5        // n — сколько раз этот стат уже оплачивался опытом
опыт = min(round(base * multiplier(n)), 5000)
base = 15 + ролл × 15
```

* первые шаги всё ещё +10 % (30 → 33 → 36 → 40 → 43), но дальше прирост **замедляется**:
  47, 51, 55, 59… для базовых 30: `30, 33, 36, 40, 43, 47, 70(n=10), 170(n=25), 533(n=54)`;
* **жёсткий потолок 5 000 опыта за одно применение** (`CAPPED_MAX_EXPERIENCE`); для базовых 30 он
  достигается примерно на 170-м применении, для свитка +7 — около 86-го;
* счётчик по-прежнему **свой на каждый стат** и лежит в `Player#getPersistentData()` под ключом
  `narutoaddon_stat_scrolls` (переживает смерть и перезаход);
* параметры кривой — `CURVE_BASE = 25`, `CURVE_EXPONENT = 2.5` в `StatScrollItem`; больше показатель —
  быстрее рост.

### Тень сюрикена: «изучена, но не показана» — убрано лишнее условие

`AbilityUnlocks.isUnlocked` держал **отдельную проверку** для `shuriken_shadow`: техника считалась
доступной только если выучена ещё и техника теневого клона (`ability:shadow_clone`). При этом узел
дерева `agility_shuriken_shadow` требует лишь `clone_focus`, поэтому технику можно было купить, но
она оставалась «неизученной» в меню (фильтр «только изученные» её прятал, и вообще любое отображение
через `isUnlocked` показывало false).

Проверка убрана: техника сама создаёт клона (`ShadowShurikenEvents#spawnClone`), умение призывать
клона для этого не нужно, а гейт дерева (`clone_focus`) остаётся. Правило на будущее: **не дублировать
условия дерева в `AbilityUnlocks`** — иначе купленный узел выглядит невыученным; если технике реально
нужна другая техника, это должно быть требованием узла (`BASE_REQUIREMENTS` + требование в `Skill`),
а не скрытой проверкой.

### Тень сюрикена: два клинка — два клона на своих местах

Клинки летят с разбросом ±1.2°, то есть до ~14 блоков (`2·tan(1.2°)·d < 0.66` — ширина хитбокса клона)
линия второго клинка проходит **сквозь хитбокс первого клона**. Раньше попадание по своему просто
снималось (`isFairTarget`), но клинок всё равно тратился: его клон спавнился в той же точке, и два тела
стояли друг в друге — видно одно. Плюс клон с 1 HP погибал от первой ответки моба или от `IN_WALL`,
если клинок уткнулся в стену (цикл `dy 0..3` двигает только вверх и вертикальную стену не обходит).

Теперь:

* попадание по своей стороне (каст, его клоны, друзья) — `event.setCanceled(true)` **и выход без
  расхода клинка**: метка остаётся, клинок летит дальше и оставляет клона там, куда долетел;
* `ShadowShurikenEvents#spawnClone` перебирает точки (`impact` + смещения по горизонтальной нормали
  взгляда, шаг `SPOT_OFFSET = 0.9`) и пропускает место, если там уже стоит другой `ShadowCloneEntity`
  (`getEntitiesOfClass` по своему хитбоксу — `level.noCollision` проверяет только блоки!);
* `ShadowCloneEntity#grantSpawnGuard(20)` — 1 секунда неуязвимости на спавне: `hurt` возвращает false,
  кроме удара самого каста (`isCasterBlow` — учитывает и `getDirectEntity()`) и источников с
  `BYPASSES_INVULNERABILITY`. Гард **одноразовый**: первый поглощённый удар обнуляет его, поэтому
  «залипший» счётчик не может сделать клона неубиваемым;
* стоимость техники поднята до 30 чакры (было 12), скидка — только от освоения (`masteryCost`).

### Тень сюрикена: пара клонов от одного клинка (вторая попытка)

Описанный выше «пропуск сквозь своих» на практике **не помогал**: клон по-прежнему чаще всего
появлялся один. Причина в связке двух вещей.

1. Оба клинка летят с одной скоростью (`shoot` 3 блока/тик) по почти одной линии (±1.2°), поэтому
   попадают в одну и ту же точку **в один тик**. Второй клинок натыкается на только что созданного
   клона первого: событие отменяется, клинок летит дальше, но его `AbstractArrow#tick` успевает
   сдвинуть позицию на **целые 3 блока** — то есть внутрь стены/земли (или за спину мобу, за десяток
   блоков от цели).
2. Дальше клинок внутри блока: `Level#clip` из середины блока даёт попадание в точке выхода из блока,
   то есть глубоко под землёй. `spawnClone` перебирал `dy 0..3` и при неудаче ставил клона **прямо в
   камень** (`moveTo(impact)`), где он умирал от `IN_WALL`: гард был одноразовый, следующий тик
   удушья его пробивал. Со стороны — «спавнится один клон».

Как сделано сейчас:

* **Клона оставляет только первый клинок.** Оба несут метку `BLADE_TAG`, но `CLONE_TAG` (нести пару) —
  только у `i == 0`. Второй клинок наносит урон и исчезает, клона не создаёт. Это снимает саму гонку:
  неважно, кто из клинков долетел первым и что на его пути стоит.
* `spawnPair` ставит **двух** клонов: одного в точке попадания, второго — на `SPOT_OFFSET` вбок
  (горизонтальная нормаль взгляда).
* `findOpenSpot` перебирает 7 смещений (вбок ±0.9/±1.8, вперёд ±0.9) × `dy 0..6` и требует
  `level.noCollision` + отсутствие другого клона в хитбоксе. Если не нашлось ничего — падает на
  `getHeightmapPos(MOTION_BLOCKING_NO_LEAVES)` и поднимается ещё до 4 блоков. Клон **никогда не
  ставится в блок**.
* `grantSpawnGuard` теперь **честное окно по времени** (20 тиков), а не «проглотить один удар»:
  `hurt` возвращает `false` всё окно, исключения — рука каста и `BYPASSES_INVULNERABILITY`.
* Попутно: метки `BLADE_TAG`/`CLONE_TAG` снимаются до спавна, чтобы повторное событие того же клинка
  не создало вторую пару; второй клинок, встретивший своих (в том числе только что созданную пару),
  просто исчезает без урона.

### Тень сюрикена: клоны-«охотники», а не эскорт

Клоны из техники бросаются на расстояние, а обычный боевой клон — эскорт: `CloneFollowOwnerGoal`
(приоритет 4) идёт за кастом и **телепортирует** к нему с 20 блоков. В результате брошенная в толпу
пара просто возвращалась к игроку, а на мобов не агрилась: все три цели клона реактивные
(`HurtByTargetGoal`, `CloneDefendOwnerGoal`, `CloneOwnerHurtBy/TargetGoal`) и требуют, чтобы что-то
уже случилось с клоном или кастом.

Сделано флагом `ShadowCloneEntity#hunter` (поле + NBT `Hunter`, в `setHunter(true)` его ставит
`ShadowShurikenEvents#spawnClone`):

* `CloneFollowOwnerGoal.canUse` → `false` для охотника: **ни ходьбы за кастом, ни телепорта**;
* все три «владельческих» таргет-гола пропускают охотника (иначе он бежал бы бить то, что ударил
  игрок, — в том числе мирную свинью);
* новый `entity/ai/CloneHuntHostileGoal` (targetSelector приоритет 5) раз в ~10–20 тиков ищет
  ближайшего `Enemy` в радиусе 24 блоков (все ванильные враждебные мобы, включая слизней и фантомов,
  которые не наследуют `Monster`), требует `hasLineOfSight`, исключает союзников и друзей каста и
  вешает цель через `setTarget`; сам бой ведут `MeleeAttackGoal`/`CloneRangedAttackGoal`, как у всех.

Грабля: `getEntitiesOfClass(Enemy.class, ...)` не компилируется — `Enemy` это маркерный интерфейс, а
не подтип `Entity`; искать надо `LivingEntity.class` + `instanceof Enemy`.

## Плащ чакры держит скорость пустой руки на 1.5 (18.11.2026)

Балансная правка после разбора урона. Кулак в 1.20.1 бьёт 4 раза в секунду, а все плоские бонусы
(свитки силы +5, дерево +2.5, `DAMAGE_BONUS` плаща +4, Strength II +6, кулак чакры +3) складываются
**до** умножения на эту скорость: 21.5 за удар × 4.1 ≈ **88 DPS**, в 4–6 раз больше лучшего оружия
сборки. Поэтому у плаща появился третий транзиентный модификатор `SPEED_MODIFIER_ID` в
`ChakraCloakAbility#applyUnarmedSpeed`: пока плащ надет и **главная рука пуста**, скорость атаки
приводится к `UNARMED_ATTACK_SPEED = 1.5` (дельта считается от текущего значения, свой модификатор
перед этим вычитается; если рука и так медленнее 1.5 — не трогаем, ускорять плащ не должен).
С оружием в руке модификатор снимается в том же тике, так что оружие сохраняет свою скорость.
`removeModifiers` снимает его вместе с бронёй и уроном (конец стойки, смерть, релог).

Итог: 21.5 × 1.5 ≈ **32 DPS** в плаще. Важное следствие, которое надо помнить при следующей правке:
**без плаща кулак с чакра-кулаком — 11.5 × 4.1 ≈ 47 DPS**, то есть плащ теперь защитный режим с
меньшим ДПС, а не усилитель урона. Если это не то, что нужно, ручка — `UNARMED_ATTACK_SPEED`
(2.0 даёт ~43 DPS, 2.5 — ~54) либо снижение плоских бонусов (сила/плащ/дерево).

Грабля: `AttributeInstance#getValue()` уже включает наш модификатор — перед расчётом дельты его надо
вычесть, иначе каждый тик скорость уезжает вниз на собственную дельту.

## Свитки техник: где они лежат после правки (18.11.2026)

Причина жалобы «свитки техник вообще не падают»: **`technique_scroll` — это не обучающий свиток**,
а тренировочный (`TrainingScrollItem`: −15 % к цене узла или +2 % освоения). Настоящие ключи —
`JutsuScrollItem` (`scroll_rasengan`, `scroll_sharingan`, `scroll_byakugan`, …), и они лежали только
в модификаторах с точными `forge:loot_table_id` ванильных структур (`scrolls_tier1/2/3`, `scrolls_end`,
`scrolls_fishing`), у боссов и в торговле библиотекаря. В сборке из 400 модов сундуки почти всегда
принадлежат модам, поэтому эти условия не срабатывали никогда, а общий `dungeons.json` (любой
`chests/`) давал только тренировочные.

Что сделано (только JSON, Java не менялась):

* `dungeons.json` (любой сундук, кроме наших) — добавлены `scroll_rasengan` 6, `scroll_multi_shadow_clone` 5,
  `scroll_sharingan` 3, `scroll_byakugan` 3. Итого 17 из 151 веса: ~6–7 % на сундук с учётом `chance 0.4`.
* `trial_rewards.json` (сейфы и спавнеры испытательных камер) — те же четыре, вес 4/4/2/2.
* `scrolls_tier1.json` — `scroll_multi_shadow_clone` 2 (к рашенгану).
* `scrolls_tier2.json` (крепость/незер) — `scroll_rasengan` 4, `sharingan` 2, `byakugan` 2, `multi_shadow_clone` 3.
* Тематические пулы в наших сундуках: `chests/naka_shrine` 60 % — шаринган 8 и все Учиха-техники
  (камуи 3, аматерасу/кагуцучи/сусано/цукуёми 2, идзанаги/идзанами/котоамацуками 1, бьякуган 1 как трофей);
  `chests/anbu_camp` 55 % — мультиклоны 8, расенган 3; `chests/samurai_dojo` 50 % — врата 8/3/2/2;
  `chests/swordsmith_forge` 45 % — кирин; `chests/ramen_stand` 35 % — расенган 6, мультиклон 2;
  `chests/inari_shrine` 40 % — бьякуган; `chests/outpost_barrel` 35 % — мультиклон 3, расенган 2.
* Уже было и осталось: `chests/dungeon` 35 % расенган/кирин, `chests/sacred_tree` 60 % (мудрец,
  расенсюрикен, врата, камуи, риннеган, чибаку), боссы (иссушитель/дракон/страж/варден — 100 %),
  рейды, торговля библиотекаря (2 уровень — расенган, 4 — шаринган/бьякуган, 5 — риннеган).

Грабля: `technique_scroll` и `scroll_<technique>` — разные предметы с разным поведением; при правках
лута не путать. Второй грабля: `AddLootModifier` при `min/max > 1` кладёт одну стопку кратности N,
а не N разных свитков — для `stacksTo(1)` предметов это распадается на отдельные стопки в контейнере,
для свитков (`stacksTo(16)`) допустимо, пока N не больше 16.

## Грабли: `Level#destroyBlock(pos, true, player)` теряет зачарования инструмента (20.11.2026)

**Симптом.** Рудокоп, Живая кирка, Широкий коп и огромный размер копают «обычной киркой»: Удача и
Шёлковое касание не работают, руда не даёт опыт.

**Причина.** `Level#destroyBlock(pos, dropBlock, entity)` роняет дропы через
`Block.dropResources(state, level, pos, blockEntity, entity, ItemStack.EMPTY)` — **пустой стак**
вместо инструмента. В лут-параметры попадает `LootContextParams.TOOL = ItemStack.EMPTY`, поэтому
Удача/Шёлковое не считаются, а `Block#playerDestroy` (где живёт опыт руды) вообще не вызывается.

**Лечение.** `util/BlockBreaking.breakWithTool(level, player, pos, tool)` — повторяет шаги
`ServerPlayerGameMode#destroyBlock`: `state.onDestroyedByPlayer(...)` → `block.destroy(...)` →
`block.playerDestroy(level, player, pos, state, be, tool)` (тут и Удача, и Шёлковое, и опыт) →
`gameEvent(BLOCK_DESTROY)`. Прочность по-прежнему тратит вызывающий через `ItemStack#mineBlock`.
Используется в `OreExcavationJutsuAbility`, `OreVeinEvents`, `WideDigEvents`, `SizeDigEvents`.

**Проверка.** Если правишь ещё одну «копающую» технику: `destroyBlock(pos, true, ...)` — красный
флаг, дроп будет без зачарований; `destroyBlock(pos, false, ...)` — нормально, если дроп не нужен.
Заодно помни порядок из `ServerPlayerGameMode`: сначала `playerDestroy` с копией стака, потом
прочность; если стак успел сломаться, дроп всё равно считается по копии.

## Грабли: «прозрачность» спектатора — это не `noPhysics`, а проверки `isSpectator()` (21.11.2026)

**Симптом.** В спектаторе, залетев в блок, видно всё вокруг, а фазовое тело Камуи — нет: чанки за стеной
пропадают и мерцают, в лаве слепящий туман, под водой синий оверлей, а само тело у всех (и у кастера в F5)
рисуется обычным непрозрачным игроком, торчащим из камня.

**Причина.** `KamuiPhaseAbility#apply` повторяет только *двигательную* половину спектатора
(`Player#tick` → `noPhysics = isSpectator()`). Вся визуальная половина ванильного клиента завязана на
`GameType.SPECTATOR` через `isSpectator()`:

* `LevelRenderer#renderLevel` передаёт `player.isSpectator()` в `setupRender`, и только там
  (`if (p_194342_ && blockState.isSolidRender(...)) smartCull = false`) отключается отсечение чанков —
  отсюда «видно сквозь стены»;
* `FogRenderer#setupFog` только спектатору расширяет туман лавы/рыхлого снега;
* `ScreenEffectRenderer#renderScreenEffect` только спектатору не рисует воду/огонь (блочный оверлей
  пропускается ещё и по `noPhysics`);
* `Entity#isInvisibleTo` + `LivingEntityRenderer` рисуют невидимых сущностей полупрозрачными (alpha
  0.15) только когда на них смотрит спектатор, а `PlayerRenderer#setModelProperties` спектатору
  оставляет только голову и шляпу.

Фазовое тело не спектатор, поэтому рендерер о нём ничего не знал. Плюс состояние стойки синкалось
только владельцу (`AddonDataSync`), так что чужие клиенты видели обычное тело.

**Лечение.**

* `network/PhasingBroadcast` + `ClientboundPhasingPacket` + `client/ClientPhasing` — состояние стойки
  едет всем, кто видит тело (включая владельца), по образцу `AuraBroadcast`. `LAST_SENT` хранит и
  entity id, и состояние: после респавна у того же `ServerPlayer` новый id, и без id в записи пакет
  не переотправлялся бы («не изменилось»).
* `mixin/client/PhasingBodyRenderMixin` — `LivingEntityRenderer#isBodyVisible` возвращает false для
  фазера: ваниль уходит в свою «призрачную» ветку (`itemEntityTranslucentCull`, alpha 0.15). Слои
  (броня, предметы, плащ, аура) скипаются `@Redirect`-ом на `RenderLayer#render` — иначе они рисуются
  поверх полной непрозрачностью. **Не** трогать `Entity#isInvisible()`: тогда `isInvisibleTo` тоже
  станет true, `getRenderType` вернёт null и тело не нарисуется вообще.
* `mixin/client/PhasingLevelRenderMixin` — `@Redirect` первого вызова `LocalPlayer#isSpectator()` в
  `renderLevel` (`ordinal = 0`) возвращает true, пока фазер — локальный игрок. В `renderLevel` два
  таких вызова: первый идёт аргументом в `setupRender` (culling), второй решает, рисовать ли своё тело
  в третьем лице — его трогать нельзя. `PhasingFogMixin` гасит лаву/порошок через `@Redirect` на
  `Camera#getFluidInCamera`, `PhasingScreenEffectMixin` — оверлеи через `@Redirect` на
  `LocalPlayer#isSpectator`.
* `ClientPhasing#set` зовёт `levelRenderer.needsUpdate()` при смене состояния локального игрока: набор
  видимых чанков пересобирается только при смене 8-блочной ячейки камеры, иначе первый момент внутри
  стены рисуется по старому набору и всё равно даёт дыры.
* `client/PhasingRenderPass` (`AFTER_SKY` → `AFTER_LEVEL`) отличает мир от GUI: превью игрока в
  инвентаре рисуется тем же `LivingEntityRenderer#render` уже после уровня, и без этого гейта фазер
  становился призраком без брони в инвентаре.
* Имя над фазером скрыто в `RenderEvents#renderNameplateEvent`.

**Грабля на будущее.** Любой «ноклип» через `noPhysics` визуально остаётся обычным игроком: ванильный
рендер не читает `noPhysics` нигде, кроме блочного оверлея. Нужен вид «как спектатор» — это отдельные
миксины на culling/туман/оверлеи, а не флаг движения.

**Грабля миксинов (поймана запуском 21.11.2026).** У `@Redirect` модификатор `static` обработчика
должен совпадать с **методом, в который идёт инъекция**, а не с вызываемым методом. `renderLevel` и
`LivingEntityRenderer#render` — instance-методы, поэтому их обработчики обязаны быть non-static
(первый параметр — получатель перехватываемого вызова: `LocalPlayer` / `RenderLayer`). Для
статических `FogRenderer#setupFog` и `ScreenEffectRenderer#renderScreenEffect` обработчики, наоборот,
static. Ошибка выглядит как `InvalidInjectionException: 'static' modifier of handler method does not
match target` и роняет клиент на инициализации, ещё до заголовка игры.

## Пакет 22.11.2026: наследование режимов клонами

Раньше клон получал только полезные зелья (`CloneModes.shareEffects`), ауру и guard
(`CloneModes#guardMax`), а всё, что режим делает с телом **атрибутом** или кодом на `Player`, до него
не доходило. Теперь у клона три канала плюс общий боевой хук:

* `CloneModes#maintainBody` (раз в 20 тиков): guard + атрибуты + `setMaxUpStep` + пул Риннегана.
  * **StepAssist**: врата, Шесть путей, Совершенный плащ, Сусаноо/Кагуцути → `maxUpStep = 2.0`;
    плащ чакры, плащ с хвостом, молния, печать 2, воля Ооцуцуки, мудрец → `1.0`; иначе `0.6`.
  * **Атрибуты**: бонус урона врат (`EightGatesAbility.meleeBonus`), воля Ооцуцуки (+10 урона,
    ×1.5 скорости), молния (×1.5…×3, шаг 0.05). UUID модификаторов — свои, у клона.
  * **Риннеган**: пул клона подтягивается до половины текущего максимума кастера, только вверх
    (`syncEyeCapacity`), иначе клон, призванный до открытия глаза, навсегда оставался с меньшим пулом.
  * **Регенерация** больше не «мёртвый» эффект: у клона 1 HP, поэтому мендинг идёт в guard
    (`REGENERATION_GUARD_SHARE`), а печати режут его (`healingFactor`).
* `CloneArms` (раз в 20 тиков): автоудары плащей — хвост плаща чакры (`3 + 3·осв.`), свип плаща с
  хвостом (`8…16` + отброс), две руки Совершенного плаща (`armDamage`). Цель — `Friends.isAggressor`,
  чакра списывается из пула клона (`useCloneChakra`).
* `CloneModes#mitigateBlow` (в `ShadowCloneEvents#onCloneHurt`), порядок как у игрока: чтение Шарингана
  (полный промах, КД 100 тиков) → адаптация Шарингана (3 %/стак, до 5) → Колесо Дхармы (×0.5) →
  врата ≥6 (`extraDamageFactor`) → Внешняя броня (×0.8) → ответ молнии (4 урона, КД 20) → guard.
  `DharmaWheel` теперь умеет любое `Entity`, а не только `Player`.
* **Удары клонов**: `TailedBeastEvents#onLivingHurt` резолвит кастера через `CloneModes.casterOf`, поэтому
  бурст/отброс/взрыв и +1 урон седьмых врат работают и для клона. `onHit` у трёх плащей и врат получил
  перегрузку `(LivingEntity striker, Player caster, LivingEntity target)`; стамина врат у клона — из его
  пула (`useCloneStamina`), свои врата он не закрывает. Кагуцути (`SharinganAdvancedEvents`) поджигает и
  от удара клона.
* **Вход в плащ** (`util/CloakEntry`): плащ чакры (1) и плащ с хвостом (2) на следующем
  `PlayerTickEvent` диспелят **всех** клонов кастера (в том числе воркеров в другой точке мира) и
  выключают режимы, которым в оболочке нет места (глаза, Сусаноо/Кагуцути, Разделённый/Совершенный
  плащ, Шесть путей, молния, печати, Внешняя броня, воля), плюс `EightGatesAbility.close`. Совершенный
  плащ (3) клонов **не** диспелит — это его привилегия, — но режимы закрывает так же. Работа
  отложена на тик, чтобы не править набор тогглов из его же цикла (CME).
* **Бьякуган** не менялся: ладонь уже шла от клона (`ByakuganEvents` через `CloneModes.isCasterStrike`).
* `CloneModes.isCasterStrike` проверен: бонусы берутся у кастера **атакующего** клона, чужой клон
  отсекается `Friends.isOwnSide`, бага не было.
* `#3` (`copyEffects` копировал и вредные эффекты при спавне) исправлен: при спавне копируются только
  полезные, как и на медленном такте.

**Бьякуган: «плёнка» пропадала после меню J.** Пост-чейн `shaders/post/byakugan.json` ставился один раз
на тик открытия глаза, а `ByakuganPostEffect` помнил только флаг `loaded`. Любой сброс пост-эффекта
стороной игры (перезагрузка ресурсов, чужой entity-шейдер, возврат камеры через `Minecraft#setCameraEntity`
→ `GameRenderer#checkEntityPostEffect`, который закрывает `postEffect` и для игрока ничего не грузит)
оставлял `loaded = true`: мир терял грейд, «жилки» на HUD оставались до переоткрытия глаза. Теперь
класс держит **идентичность** `PostChain`: при открытии глаза грейд ставится сразу, а дальше раз в 5
тиков `GameRenderer#currentEffect()` сверяется с тем, что класс загрузил сам, и грейд возвращается,
если цепочку убрали (и не трогает чужой эффект; при открытом экране перезагрузку не делает, чтобы меню
не превращалось в перезагрузку каждый кадр; неудачная загрузка не ретраится до закрытия глаза).




