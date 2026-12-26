# Грабли

> Часть разбитого справочника (бывший `AGENT_NOTES.md`). Индекс — `notes/README.md`.

* **Серверный `LivingEntity#jumping` у игрока всегда false, если он не едет верхом.** В 1.20.1
  `ServerboundPlayerInputPacket` доходит до `ServerPlayer#setPlayerInput`, но тот применяет
  `xxa/zza/jumping` только внутри ветки `isPassenger()`. Поэтому любые серверные проверки
  «игрок держит пробел» (`LivingEntityJumpingAccessor`) для обычного игрока не работают: ввод
  прыжка/приседания надо читать на клиенте (`LocalPlayer#input`, `ClientChakraThreadPhysics`) или
  слать отдельным пакетом. `isShiftKeyDown` на сервере при этом обновляется отдельным
  `ServerboundPlayerCommandPacket` и работает.

* **Мобы из модпака могут «перерасти» процентную защиту режимов арифметикой, а не багом.**
  В сборке Cisco стоят `autoleveling` и `l2hostility`: AutoLeveling даёт **+0.8 attack damage за
  каждый уровень** (уровень = 0.007 за блок от спавна, максимума нет), а L2 Hostility добавляет
  **+2 % урона за свой уровень** (`damageFactor = 0.02`, `maxMobLevel = 3000`, адаптивный уровень
  растёт с убийствами). Эндермен с базовыми 7 урона на 10–20 тыс. блоков и L2-уровне 60–200 бьёт на
  сотни. Восемь Врат дают 95 %, но `IncomingDamageFloorEvents.DR_FLOOR = 0.35` возвращает 35 %
  сырого урона на стадии `LivingHurtEvent`, а magic не режется бронёй — при сыром ударе ~286+ даже
  8 Врат не спасают 20 HP. Поэтому добавлен `modeIncomingDamageCapPercent` (default 50): под любой
  активной стойкой один удар другого существа не может снять больше половины максимума HP; кап
  стоит и на `LivingHurtEvent`, и на `LivingDamageEvent`, потому что L2 Damage Tracker переписывает
  урон повторно на пост-броневом событии. Самоурон и анонимный скриптовый урон не капятся.
  Это не иммунитет: несколько ударов по-прежнему убивают.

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
  (`src/generated/resources` пуст), поэтому JSON-ы типов урона (`fireball`, `water_bullet`) лежат руками в `src/main/resources/data/narutoaddon/damage_type/`.
  `gate_backlash` удалён: backlash идёт через `setHealth`, а не через damage pipeline, поэтому JSON,
  регистрация были мёртвым кодом. Если файла нет,
  `NarutoDamageTypes#getDamageSource` падает с `Missing key in ResourceKey[... narutomod:<name>]`
  в первый же момент, когда снаряд попадает по цели, и **роняет сервер**. Поэтому в
  `NarutoDamageTypes` есть только те ключи, на которые есть JSON. Добавляешь новый тип урона — сразу пиши и JSON.
* **Ванильная регенерация от еды.** При сытости ≥ 18 и насыщении игрок лечит до 2 HP/с. Врата P1
  теперь разрешают лечение на всех восьми ступенях: их экспоненциальный само-дренаж рано или поздно
  перекрывает любой постоянный реген. Полный запрет лечения остаётся только у красной пилюли
  Акимичи (`CRITICAL_EXHAUSTION`, `PlayerEvents#livingHeal`).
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
  **Senrigan Guidance — единственное намеренное исключение:** сквозь стены, LOS не проверяется.

* **Текстуры предметов/блоков.** В моде они лежат в легаси-папках `textures/items/` и `textures/blocks/`
  (множественное число, как в 1.7.10), а в 1.19.4+/1.20.1 атлас собирается из директорий
  `textures/item/` и `textures/block/` (единственное число) плюс описаний атласа. Поэтому в моде есть
  `src/main/resources/assets/minecraft/atlases/blocks.json` с `directory`-источниками на `items/` и
  `blocks/`. Без него в логе 79 предупреждений `Missing textures in model ...` и все предметы
  фиолетово-чёрные. **Описание атласа обязано лежать в namespace самого атласа** (`assets/minecraft/atlases/blocks.json`);
  файл в своём namespace (`assets/narutomod/atlases/blocks.json`) не читается вообще (проверено:
  `SpriteResourceLoader.create` ищет `atlases/<path>.json` в namespace атласа, а `getResourceStack`
  склеивает описания из всех паков — поэтому ванильные источники при этом не теряются).
* **3D-модель предмета должна отдавать GUI плоской иконке.** Если основной моделью предмета поставить
  кубическую `*_model.json` (элементы в 16-юнитовой сетке), инвентарь рисует крошечный повёрнутый куб,
  а без `gui_light: "front"` его грани ещё и затемнены — иконка выглядит сломанной (так было у пилюль
  Акимичи `spinach_pill`/`curry_pill`/`chili_pill`). Правильно — `loader: forge:separate_transforms`:
  `base` = 3D-модель (в руках), `perspectives.gui/ground/fixed` = `*_flat.json` на `item/generated`
  со спрайтом `narutoaddon:items/<name>`. Так сделаны `kiba` и `kabutowari`; у пилюль `_flat`-модели
  уже лежали рядом неиспользованными.
* **OBJ-оружие из Mathioks (1.7.10): ключ `flip_v`, а не `flip-v`.** Forge 1.7.10
  `WavefrontObject` всегда переворачивал V (`1 - v`), поэтому текстуры портированных OBJ ждут
  перевёрнутой V. В Forge 1.20.1 `ObjLoader` читает **`flip_v`** (подчёркивание); ключ
  `flip-v` с дефисом молча игнорируется, и развёртка едет по вертикали. Нормали в
  `assets/*/models/weapon/*.obj` тоже должны быть повёрнуты тем же преобразованием, что и
  вершины: после нормализации осей старые `vn` смотрят мимо граней, и мечи в руках тёмные.
* **`RenderSystem.clear(GL_DEPTH_BUFFER_BIT)` в `AFTER_LEVEL` — не способ рисовать «сквозь стены», если
  включён шейдерпак.** Так делали `OreSenseRenderer` и `ClientRevealRenderer` (кубы руды/механизмов), и
  в ваниле это работало, а с Iris/Oculus/OptiFine просмотр сквозь породу пропадал: depth-буфером владеет
  пак и строит по нему кадр, так что очистка из мода после его финального прохода ненадёжна (метки
  пропадают). Рисовать «сквозь стены» надо **выключением depth-test** (`RenderSystem.disableDepthTest()`
  + `depthMask(false)`), не трогая буфер: в ваниле метки видны так же, а пак продолжает получать честный
  depth. Тот же приём — в `SensingEspRenderer` (оболочки чакры) и `ClientRevealRenderer`.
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
* **Старые чанки Камуи хранят `void_start_platform`.** No-op decoration чинит только новые чанки; в
  мире, созданном раньше, над `CASTER_ARRIVAL` (0,7,0) остаётся кобблстоун. `Entity#teleportTo`
  коллизии не разрешает, поэтому координатный телепорт ставит тело **внутрь блока** — игрок
  «замирает» и не может двинуться. Любую посадку в карман и спасение из бездны гнать через
  `KamuiJutsuAbility#safeStandingSpot` (опора под ногами + два свободных блока тела), а не через
  голые координаты.
  * Плита `VoidStartPlatformFeature` — **33×33** вокруг (8,8) на высоте `origin.y + 3`, то есть она
    накрывает не только `CASTER_ARRIVAL`, но и **точку прилёта затянутого тела** `TARGET_ARRIVAL`
    (3,7,0). Именно поэтому затянутый друг/моб раньше оказывался внутри блока.
  * **Затянутое тело появляется там, где кастер последний раз стоял в кармане** (решение владельца
    от 04.12.2026, задача 543): `KamuiJutsuAbility#pullArrival(ServerLevel, Player)` первым делом
    читает якорь кастера `KAMUI_ANCHOR` (`rememberedInterior`), прогоняет его через
    `safeStandingSpot` и ставит тело туда — это та же точка, куда кастер попадёт следующим входом,
    а не фиксированный первый столб. Нет якоря (кастер ещё не был в кармане) или под точкой нет
    опоры → `defaultArrival` (точка входа кастера), затем старые колонки `PULL_COLUMNS` как
    последний резерв. Занятую точку `nearbyStandingSpot` сдвигает на свободный блок рядом (смещения
    `SPOT_OFFSETS`), а не на далёкий столб.
  * Правило: **новая точка посадки в кармане — только через `safeStandingSpot`/`pullArrival`**.
    Список дверей: свой тап (rememberedArrival/defaultArrival), затягивание (pullArrival), спасение
    из бездны (safePillar). Голые координаты в карман не телепортировать никогда.
* **Якорь, привязывающий тело, должен помнить измерение.** `SenriganFreecamEvents` держал голый
  `Vec3`: при входе в Камуи он тянул тело на координаты обычного мира уже внутри кармана, и это
  дралось с `catchFromVoid` (тело падало, спасение возвращало его на столб, якорь снова бросал вниз).
  Храните `dimension + pos` и на смене мира перехватывайте якорь на текущей позиции тела.
* **Телепорт игрока из тика игрока сервер не сохраняет.** `ServerGamePacketListenerImpl#tick`
  (`runServer`) делает `resetPosition(); player.doTick(); player.absMoveTo(firstGoodX, ...)`, поэтому
  позиция, записанная внутри `LivingTickEvent`/`PlayerTickEvent` (они летят из `doTick`), откатывается
  в конце того же тика. `connection.teleport` при этом успевает поставить `awaitingPositionFromClient`
  и отправить пакет, а `handleMovePlayer` до принятого `ServerboundAcceptTeleportationPacket` **игнорирует
  все пакеты движения**; при повторной выдаче телепорта `awaitingTeleport++` делает летящий ack
  «просроченным». Если такой телепорт выдавать каждый тик (как делал `KamuiEvents#catchFromVoid` при
  падении в бездну), тело на экране стоит на столбе, но не двигается несколько секунд — пока ack
  случайно не попадёт между тиками. Лечение: **телепорт только из промежутка между тиками** —
  `server.tell(new TickTask(server.getTickCount() + 1, ...))`, как в `KamuiSwirlTeleport#schedule`,
  плюс флаг «спасение уже в очереди» на UUID. Тот же капкан есть у `SenriganFreecamEvents`, если якорь
  дёргает тело каждый тик. Он же бил по Вратам Дхармы: вход в куб выдавался из `PlayerTickEvent`,
  откатывался, и страж `DharmaCells.insideOwnRoom` успевал увидеть тело на старых координатах и
  выбросить кастера с `jutsu.fail.dharma_cube.notyours` (а выход терял `RETURN_KEY` и уносил игрока
  на спавн). Вход, выход и выброс теперь идут через `TickTask`, точка возврата снимается в момент
  выполнения телепорта.
* **`ServerPlayer#teleportTo` через измерение не пересылает опыт.** Этот путь (им ходят все дверки
  аддона: Камуи, шаг к другу, Врата Дхармы) отправляет `ClientboundRespawnPacket`, и клиент создаёт
  новый `LocalPlayer` с опытом 0/0/0. Ванильный портал спасает тем, что `ServerPlayer#changeDimension`
  сбрасывает `lastSentExp = -1`; в `teleportTo` этого нет, поэтому `doTick` считает, что клиент опыт
  уже знает, и `ClientboundSetExperiencePacket` не уходит. Итог: полоса и цифра уровня исчезают, пока
  игрок не получит/не потратит хоть один опыт. Лечение — на `PlayerEvent.PlayerChangedDimensionEvent`
  заново отправить `ClientboundSetExperiencePacket(experienceProgress, totalExperience,
  experienceLevel)` (см. `PlayerEvents#onChangedDimension`). Тот же приём понадобится любой новой
  технике, которая меняет измерение через `teleportTo`, а не через `changeDimension`.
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

**Клоны и «сами собой появившиеся» вещи при открытом Сеннигане.** `events/SenriganThreatEvents`
(строки над мобами: имя, HP, эффекты, иконки лута) для превью **прокручивает лут-таблицы** всех живых
существ в 32 блоках — по 8 раз на сущность. Прокрутка шла с **кастером в роли убийцы**
(`DAMAGE_SOURCE = playerAttack(player)`, `KILLER_ENTITY`/`LAST_DAMAGE_PLAYER = player`) и через
`LootTable#getRandomItems`, то есть **с глобальными лут-модификаторами** сборки. Любой модификатор с
побочным эффектом (выдать предмет «убийце», отметить моба как обысканного, начислить прогресс)
срабатывал на каждой такой прокрутке. Итог: включил глаз рядом с фермой — и в инвентаре «сами собой»
появляются курица, рыба и эндержемчуги, которых никто не убивал; снаружи это выглядит как телепорт
добычи к игроку.
Лечение: превью крутится **raw** (`LootTable#getRandomItemsRaw`, без `ForgeHooks.modifyLoot`) и **без
игрока в контексте** (`DAMAGE_SOURCE = damageSources().mobAttack(entity)`). Правило: «примерка» лута
не должна ни проходить через глобальные модификаторы, ни выдавать игрока за убийцу — иначе превью
превращается в настоящую добычу.
**Позже превью стало судьбой:** карточка показывает **один** детерминированный ролл (seed из
`entity.getUUID()`), он же запоминается в `FATE` и подставляется **в сам ролл лута**
(`mixin/common/LootTableFateMixin` отдаёт его с головы приватного
`LootTable#getRandomItems(LootContext)`, так что генерация и глобальные модификаторы не выполняются),
когда моб умирает от руки кастера **или его теневого клона** (клону дроп
достаётся через `ShadowCloneEvents` в мешок). Подменять `LivingDropsEvent` поздно: модовые
«телекинезы» раздают лут **внутри** `LootTable#getRandomItems`, до события дропа, поэтому карточка
расходилась с тем, что уже лежало в инвентаре. Прокрутка для превью по-прежнему raw (без глобальных
модификаторов) и без игрока-убийцы; игрок в контексте нужен только настоящему роллу ради looting
(`LootingLevelEvent` → «Взгляд удачи» +3).
Отдельно от этого «Взгляд удачи» (`SenriganLuckEvents`) **по-настоящему** даёт Looting III на убийства
игрока, а `SenriganFortuneMixin` — Fortune III на дроп блоков; это штатные эффекты глаза, а не утечка.

## `remap = false` на `@Redirect` съедает и селектор метода

`@Redirect(..., remap = false)` отключает ремап **всей** инъекции, включая её `method = "..."`. В
рефмап такой селектор не попадает, и в дев-игре миксин применяется (`getRandomItems`), а в собранной
SRG-игре — нет (`m_230923_`), потому что имя не переписано. Падает `InvalidInjectionException`
«could not find any targets matching '<method>'», за ним — «Mixin config failed to apply», Forge
помечает мод как broken, и дальше сыпется чужой код (в сборке Beyond Depth это был
`YungsCaveBiomes` с `Registry is already frozen`). Так аддон 1.0.0 один раз уже не запустился.

Правило: `remap = false` ставить на **`@At`** (`@At(value = "INVOKE", target = "Lnet/minecraftforge/...;...",
remap = false)`), а не на инъекцию, если цель — форджевский метод. Ещё надёжнее — вообще не цепляться
за внутренности чужого метода: инжект в HEAD/RETURN самого целевого метода переживает смену патча.
Проверять на собранном jar в реальной сборке: `compileJava` этого не поймает — он идёт в моджанг-именах.

## Базовая дорога каста и гейты

базовая не спрашивает ничего: `com.sekwah.narutomod.network.c2s.ServerAbilityChannelPacket` (START)
зовёт `NinjaData#setCurrentlyChanneledAbility` напрямую, а `handleCost` вызывается только в базовом
тик-апкипе. Хуже того, отказ апкипа база трактует как «чакра кончилась» и через тик зовёт
`performServer` с накопленными тиками (внешние исходники базы, `NinjaData`, строки ~346-350) — то есть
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
* **Ложное «Вы прекратили удерживать» вместо причины.** Канал открывался до проверки цены/КД, первый
  апкип отказывал, и база закрывала канал через `NinjaData#setCurrentlyChanneledAbility(player, null)`,
  которая всегда печатает `jutsu.channel.stop`. Сообщение приходило в том же тике, что и настоящая
  причина, и затирало её в action bar. Лечение: `Ability#canStartChannel` (по умолчанию проверяет
  `Ability.Cooldown`, спрашивается из `AbilityProxy#allowsStart`) не даёт каналу открыться на КД;
  `bridge/ChannelEnd` помечает серверное завершение, `BaseChannelStartGateMixin#narutoaddon$silenceServerEnd`
  чистит состояние без generic-строки, а самозакрывающиеся техники (`TailedBall`, `EightGates`,
  `Rotation`, `ChakraThread`, `ChakraGrip`, `DharmaEye`, `SizeEvents`, `MindTransfer`) зовут
  `ChannelEnd#end`. Молчаливые отказы `handleCost` (KusaGiri, MindTransfer, Katsuyu, Yin-Yang,
  ChakraTransfer, BladeRain, BoneBullets, ShadowGrab, OuterPathChains, UniversalForce, Genjutsu,
  GoldenWheel/GravityDrill/TelekinesisLoot/ZeroGravity/SizeShift/SpaceDrill/SewingLock) теперь
  печатают причину и на поздних тиках, а не только на первом.
Известное отличие, оставленное сознательно: `Ability#emitNoise` (шум техники для скалк-сенсоров ивардена) зовётся только нашими пакетами; на базовой дороге база шлёт общий `JUTSU_CASTING` лишь при
непустом `castingSound`, поэтому «беззвучные» техники с комбо всё же шумят, а громкие — нет. Чинить
отдельно и осторожно: `performServer` у стоек и каналов зовётся каждый тик, шум оттуда полился бы
потоком.

## Миксин на `Block#getDrops`, который зовёт сам себя

`mixin/common/SenriganFortuneMixin` («Взгляд удачи» Сеннигана) вешался на
`Block.getDrops(state, level, pos, be, entity, tool)` и из инжекта вызывал **тот же статический метод**
с копией инструмента, зачарованной на Fortune III. Пока копия читалась как Fortune III, всё сходилось;
а вот у **пустой руки** `ItemStack.EMPTY` зачарование не несёт (`copy()` возвращает тот же синглтон,
тег на `EMPTY` не читается через `EnchantmentHelper` — там ещё и хук Placebo
`EnchantmentHelper.getEnchantmentLevelSpecific`), проверка на голове метода не срабатывала, и вложенный
вызов снова попадал в инжект. Итог — `StackOverflowError` на первом же разрушенном блоке:
`Block.handler$…$fortune` ↔ `Block.m_49874_`, а в стеке видно `placebo.events.PlaceboEventFactory`.
Проявилось ровно на **Переселении разума**: инвентарь кастера уезжает в сессию, в руках пусто, игрок
ломает блок телом клона — краш сервера.

Лечение: из инжекта **не звать подменяемый метод**, а собрать `LootParams` самому и отдать
`state.getDrops(builder)` (тот же набор параметров, что у ванильного перегруза: `ORIGIN`, `TOOL`,
`THIS_ENTITY`, `BLOCK_ENTITY`), пустую руку пропускать. Правило на будущее: `@Inject` в метод, который
собираешься вызвать из инжекта, — это рекурсия; либо рекурсия-флаг, либо вызов более низкого слоя
(`state.getDrops(builder)` вместо `Block.getDrops(...)`).

## Скидки на офферах: `stopTrading` сбрасывает диффы раньше, чем `removed`

Скидка «Внушения» (`mixin/common/SuggestedTradeMixin`) и «Симпатии торговцев» Сенригана
(`events/SenriganTradeEvents`) правят `MerchantOffer#specialPriceDiff`. При закрытии окна порядок такой:
`MerchantMenu#removed` → `super.removed` → `trader.setTradingPlayer(null)` → у **ванильного** `Villager`
`stopTrading()` → `resetSpecialPrices()` обнуляет все диффы. Наш хук `removed` (TAIL) в этот момент видит
уже нули. Если «вернуть как было» безусловно (`setSpecialPriceDiff(before)`), то после закрытия вернётся
старая геройская/репутационная скидка и на следующем открытии `updateSpecialPrices` наложит её ещё раз —
цены начнут уползать. Поэтому откат делается только при совпадении текущего диффа с тем, что мы
поставили (`current == after`), а `Villager` вообще пропускается: он уже всё обнулил сам. Для мод-торговцев
(странствующий торговец, Goblin Traders, Stoneborn, Ribbit, Stratling, Red Merchant) своего сброса нет —
там откат обязателен, иначе дешёвые цены останутся всем следующим покупателям. Ещё одна грабля:
у странствующего торговца и Red Merchant окно закрывается без сброса, а у Goblin/Stoneborn меню вообще
может не открыться (нет места, уже есть покупатель) — поэтому Сенриган откатывает скидку не по событию
меню, а по тику: когда `getTradingPlayer()` снова пуст и грейс в 2 тика истёк. Тест на будущее: правя
`specialPriceDiff`, всегда помни, что его могут обнулить *до* тебя, и проверяй фактическое значение, а не
надеясь на порядок хуков.

## `%s` в lang: одиночный `%` ломает всю строку

`TranslatableContents` понимает только `%s`, `%N$s` и `%%`. Любой другой процент — в том числе обычное
«95% mastery» или «10% less» — не матчится шаблоном, и `decompose` уходит в fallback: строка выводится
**сырым шаблоном**, поэтому игрок видит literal `%s` вместо подставленного названия. Симптом: сообщение
вида «%s требует 95% освоения» или «%s needs 95% mastery». Лечение — `95%%`, `10%%` и т.п. Если в строке
нет ни одного `%s`, fallback визуально не отличим от нормального текста, но строка остаётся минным полем:
добавишь в неё плейсхолдер — сломается. `check_lang.py` теперь делает такие строки с плейсхолдером
жёсткой ошибкой, а строки без плейсхолдера — предупреждением (в отчёте `tmp/lang_report.md`).
Конкретный найденный случай: `jutsu.fail.kamui.mastery` и `commands.narutomod.nature.set`.

Зачарования: мод **Enchantment Descriptions** ищет `enchantment.<namespace>.<path>.desc`; без него
в тултипе печатается сырой ключ (например, `enchantment.narutoaddon.senin_regen.desc`). Шесть
зачарований аддона получили `.desc` в `en_us`/`ru_ru`, а `check_lang.py` теперь требует `.desc`
для каждого `ENCHANTMENTS.register(...)` в `NarutoEnchantments`.

## Предпосылки в тултипе дерева: `SkillTree.hasUnlock` — не весь набор

`AbilityUnlocks.baseRequirements` смешивает жёсткие гейты `BASE_REQUIREMENTS` и мягкие связи
`TechniqueDependencies`. Среди них есть **базовые** техники (`leap`, `chakra_charge`,
`substitution`): они известны с первого тика, в `SkillTree`-наборе их нет, и сервер считает их
изученными через `AbilityUnlocks.isBasic`. Клиентский тултип `SkillTreeScreen.baseGate` проверял
только `SkillTree.hasUnlock` и потому писал «Сначала изучите ability:leap» / «ability:chakra_charge»
— ложный гейт плюс сырой ключ. Лечение: пропускать `AbilityUnlocks.isBasic` и для баз без узла
использовать `JutsuScrollItem.abilityName(id)`, а не `Component.literal(base)`. Правило на будущее:
в UI для ability-предпосылок спрашивать `AbilityUnlocks` (или `isBasic`), а не один `SkillTree`.

## `strain`/`gateStrain` — только синк, не сохранение

`modeStrainSeconds`, `gateStrainSeconds`, `restedTimer` и `modeElapsed` живут **только в сессии**.
Они уходят клиенту в `serializeSyncNBT` (`ClientboundAddonDataPacket`), но в `serializeNBT` не
попадают. Если добавить их в сейв, игрок после перезахода начнёт с «горячей» кривой, хотя режим
уже неделю как выключен. Проверка: релог должен начинать свежий вход (`strain = 0`), а сон —
обнулять оба счётчика и ставить rested.

## Сон работает только естественный

`PlayerEvents#onWakeUp` (`events/PlayerEvents.java:156–181`) требует трёх условий одновременно:
не клиент, не `wakeImmediately()` (то есть не сбили с постели), **`level().isDay()`** и включённый
ниндзя-режим. Попытка «посушить» кровать днём ударом или проснуться ночью ничего не даёт — это
намеренный анти-фарм. Бафф `restedTimer` ставится только вместе со сбросом strain
(`sleepResetsStrain`), по умолчанию на 30 с (`restedBuffSeconds × 20`).

## Капы `ModeHasteRules`: нельзя складывать скорости вручную

`abilities/ModeHasteRules.java:50–77,176–179` держит **три капа**: скорость атаки 4.0, haste 4 и
общий множитель копания ×8. Вклад каждого режима умножается на `0.55 + 0.45·mastery`, и только
**одно лучшее тело** попадает в сумму (`bestBody`, `:224–243`); форма Гудодама — слой поверх тела,
а не второй претендент (`:162–166`). Поэтому новая техника, которая пишет свой `ATTACK_SPEED`-
модификатор или эффект `DIG_SPEED`, посчитает тот же множитель дважды. Единственный
модификатор, который мод должен писать на игрока, — `narutoaddon:mode_haste` с фиксированным UUID.

**Лук не читает `ATTACK_SPEED`.** Заряд лука — это `useItemRemaining` в `LivingEntity`, и ускорять
надо тик `updatingUsingItem`, а не `getUseItemRemainingTicks`: геттер пишется обратно в поле в
`updateUsingItem` (`LivingEntity.java:2937`), и подмена геттера даёт разгон/срыв использования.
`mixin/common/BowDrawSpeedMixin` списывает лишние тики в `HEAD updatingUsingItem` по множителю
`ModeHasteRules#drawSpeedMultiplier = 1 + attackSpeedBonus/4`; этот же счётчик кормит выстрел,
анимацию натяжения и predicate `pull`, поэтому они не расходятся.

## Transient-модификатор не сохраняется, а `PersistentData` — сохраняется

`AttributeInstance#save()` пишет на диск **только `permanentModifiers`** (`mc_sources/...
/AttributeInstance.java:165–175`), а `addTransientModifier` живёт до конца сессии:
перезаход, респавн и пересборка тела в новом измерении его не переживают. При этом
`player.getPersistentData()` — обычный NBT игрока (`ForgeData`) и переживает всё.

Отсюда правило: **нельзя запоминать «я уже применил модификатор со значением X» в persistent data.**
После перезахода модификатора нет, память осталась, и проверка «значение не изменилось» тихо
пропускает повторное применение. Сравнивать надо живой модификатор:
`attr.getModifier(uuid)` и его `getAmount()` — так делает `ChakraCloakAbility#applyModifier`.
Именно на этой грабле врата переставали давать `ATTACK_DAMAGE` после перезахода (исправлено
29.11.2026, см. `journal/2026-11-29-gate-bonus-relog.md`).

**Эффекты — наоборот, сохраняются.** `MobEffectInstance` пишется в NBT игрока, поэтому баффы
врат (Speed/Jump/Resistance, применение невидимое, `duration = 200`) после перезахода висят ещё
до 10 секунд при `gateCount = 0`. Их снимает `EightGatesAbility#clearLeftovers` на
`PlayerLoggedInEvent`; от зелий они отличаются `!isVisible()`.

Исключение по замыслу — свитки статов: они дают **permanent** модификаторы, потому что бонус
должен пережить смерть и перезаход (`StatScrollItem#applyAttribute`). А щит чакры наоборот
хранит очки в NBT, а модификатор брони — transient, поэтому `PlayerEvents#onPlayerLoggedIn`
восстанавливает его вручную.

## Флаг ≠ покупка (`claimBossMilestone` против `canPurchaseUnlock`)

`claimBossMilestone(id)` просто ставит персональную галочку за босса. Купить узел можно только
если `AbilityUnlocks.canPurchaseUnlock(skill, ninjaData)` вернёт true: помимо флага он проверяет
предков, очки, scroll-gate, `BASE_REQUIREMENTS` и (при `hardProgressionEnabled`) список
`ProgressionRules.requiredBossMilestones`. Прямой вызов `claimBossMilestone` из команды `/naruto
debug boss` не открывает сам узел — он лишь снимает один из гейтов. И наоборот: майлстоуны
проверяются только при покупке (`ServerUnlockSkillPacket`) и в UI дерева, а не при каждом касте,
поэтому флаг, выданный после покупки, уже ничего не меняет. `"NarutoWorldFlags"` как мировой
источник правды не существует — не ищи и не добавляй его.

## `@Redirect` — одноосная точка: чужой мод вытесняет наш и роняет клиент

`@Redirect` на один `INVOKE` может быть только один на всю игру. Если два мода перенаправляют
один вызов, Mixin выбирает победителя по приоритету (при равном — по порядку загрузки), а
проигравший получает `@Redirect conflict. Skipping ...` и **обязательную** проверку `(0/1)
succeeded`, то есть `InjectionError` при инициализации. В сборке `Cisco's Fantasy Medieval RPG
[Dragonfyre]` так столкнулись `apoli` (Origins) и `PhasingBodyRenderMixin` на
`LivingEntityRenderer#render` → `RenderLayer#render`: клиент падал в
`EarlyLoadingException ... Could not execute entrypoint stage 'client'` из `betternet if`, хотя
виноват был наш косметический миксин.

Что сделано:
* `PhasingBodyRenderMixin` больше не редиректит `RenderLayer#render`. Слои (броня, плащ, аура,
  предмет в руках) скрываются тем, что в `HEAD` `LivingEntityRenderer#render` список `layers`
  запоминается и очищается, а в `RETURN` возвращается на место. Список принадлежит экземпляру
  рендерера и рендер идёт одним потоком, поэтому конфликтовать не с кем; шапка стека на каждый
  вызов (`LinkedList`, допускает `null`) — на случай вложенного рендера тем же рендерером.
* Остальные «фазовые» redirects (`FogRenderer#setupFog`, `LevelRenderer#renderLevel`,
  `ScreenEffectRenderer#renderScreenEffect`) получили `require = 0`: если модпак уже занял точку,
  наш redirect просто не применится, и пострадает только картинка.

Правило: косметический миксин не должен уметь ронять игру. Либо `@Inject` в `HEAD`/`RETURN`
самого метода (инъекций на одну точку сколько угодно), либо `require = 0` у `@Redirect`.
Поднимать свой приоритет, чтобы «победить», нельзя — у чужого redirect проверка тоже может быть
обязательной, и тогда точно так же падает он.

## 8. Взрывы снарядов и урон по своему кастеру

`Level#explode(entity, x, y, z, radius, ExplosionInteraction.NONE)` **не щадит никого**, включая
того, кто этот взрыв создал: `NONE` отключает только разрушение блоков, а ванильный урон по телам
остаётся. Поэтому снаряд, который спавнится в руке и детонирует рядом (сфера Тенсейгана
`ChakraOrbEntity`, шар хвостатого `TailedBallEntity`, расенсюрикен), бьёт кастера собственной
вспышкой — даже если ручной AoE-цикл рядом уже отфильтровал `owner` и `Friends.isOwnSide`.

Лечение — `events/ExplosionEvents#onExplosionDetonate`: по `event.getExplosion().getDirectSourceEntity()`
узнать снаряд, взять `getOwner()` и выкинуть из `event.getAffectedEntities()` всех, для кого
`Friends.isOwnSide(owner, entity)`. Это заодно снимает с союзников отбрасывание. Новый снаряд со
взрывом — добавь ветку в этот обработчик, иначе жалоба «техника бьёт меня самого» вернётся.

Порядок важен: сначала фильтр взрыва, потом отдельный ручной урон по области (если он есть), иначе
урон по врагам задвоится, а по своим — нет.

## 9. `LivingHurtEvent` — это урон ДО брони; пул «вместо здоровья» списывать в `LivingDamageEvent`

Forge вызывает `LivingHurtEvent` в начале `LivingEntity#actuallyHurt`, **до**
`getDamageAfterArmorAbsorb`/`getDamageAfterMagicAbsorb`, и только после него считает броню, чары,
поглощение и `LivingDamageEvent` (там уже `event.getAmount()` — то, что тело реально потеряет).

Поэтому щит, который стоит «вместо здоровья» (Сусаноо, `SusanooAbility#absorb`), нельзя списывать в
`LivingHurtEvent`: он тратил очки на сырое число, а тело потеряло бы меньше — с обычной бронёй удар
на 20 приходит как ~12, а на 10 — как ~4, то есть щит мог сгорать в 1.5–3 раза быстрее, чем спасал.
Списывать пул надо в `LivingDamageEvent` (см. `SharinganAdvancedEvents#onLivingDamage`) и возвращать
остаток через `event.setAmount`. Побочный эффект правильного порядка: золотые сердца (absorption)
теперь тратятся раньше щита, а не щит вместо них. Реакции на «меня ударили» (уклонение, иллюзии,
поджог Кагуцути) остаются в `LivingHurtEvent` — они должны видеть сырой удар и уметь его отменить.

## Shift-вариант техники: `Ability.ShiftCast`, а не `player.isShiftKeyDown()`

Если у техники есть отдельное поведение «с зажатым Shift» (снять стойку, выбрать другое чтение),
нельзя решать это по серверному `player.isShiftKeyDown()` в `handleCost`: клиент шлёт sneak
отдельным пакетом, и на кадре, когда комбо завершилось, серверный флаг может отставать на тик.
Правильно — `implements Ability.ShiftCast`, в `castWithShift(player, shift)` записать флаг в
`player.getPersistentData()`, а в `handleCost` прочитать его и сразу удалить (одноразовый
`SHIFT_TAG`), с `player.isShiftKeyDown()` только как фолбэком для дорог без пакета. Так сделано у
`KagutsuchiAbility` (гашение пламени) и `ChakraShieldAbility` (развеивание щита); `ShiftCast`
вызывается в `ServerAbilityActivatePacket` только для `INSTANT`-техник.

Тогглы идут другим путём: у стойки Shift-чтение передаётся через
`Ability.Retoggle#onRetoggle(player, ninjaData, shift)` (перегрузка по умолчанию делегирует в
2-арг, `ServerAbilityActivatePacket` передаёт `msg.shift`). Для **одиночного** комбо (проклятая
печать `3223`, не входящая в `ComboGroup`) нажатие уходит базовым пакетом без модификатора,
поэтому клиентский `ComboModifierMixin` отправляет Shift-нажатие по стойке с маркером
`Ability.ShiftCloses` аддон-пакетом с `shift=true`; серверный `player.isShiftKeyDown()` остаётся
только резервом для базового пути. Иначе Shift+нажатие то углубляет печать, то закрывает —
в зависимости от того, успел ли sneak-пакет дойти до сервера.

* **Конус дыхания считается от глаз и потому промахивается по земле.** `BreathCone.insideCone`
  сравнивает направление на **центр блока** с полууглом `CONE_COS = 0.55` (~56°). Огонь, костёр или
  кучка руды на земле в паре шагов или под ногами оказываются «круче» полуугла, хотя струя их
  визуально накрывает: глаза на 1.62 блока выше ступней, и при взгляде вперёд угол до блока у ног
  доходит до ~60–90°. Поэтому у воды два дополнительных правила: `BreathCone.inCorridor`
  (`2 + 0.3·along` блока от линии прицела, до `range`) для руды и `BreathCone.forEachJetBlock`
  (конус **или** коридор) для тушения огня. Если добавляешь блоку «попадание струёй», не ограничивайся
  `forEachConeBlock`.

## Жареный дроп мобов: `is_on_fire` читается в момент лут-ролла, поэтому огонь надо ставить ДО урона

Ванильные лут-таблицы животных (cow/pig/chicken/sheep/rabbit, hoglin) жарят мясо функцией
`minecraft:furnace_smelt` под условием `entity_properties.flags.is_on_fire`, то есть
`Entity#isOnFire()` = `remainingFireTicks > 0`. Флаг проверяется внутри `dropAllDeathLoot`, который
вызывается из `LivingEntity#die` прямо в том же вызове `hurt`. Отсюда правило: если техника должна
оставить после смертельного удара жареную еду, `setSecondsOnFire(...)` ставится **перед** `hurt`, а не
после и не под `if (target.isAlive())` — иначе одноударное добивание отдаёт сырое мясо. Так исправлено
огненное дыхание (`FireBreathJutsuAbility#scorch`). У Аматерасу ванильного огня нет вообще (`ignite`
гасит его и держит свой таймер), поэтому там работает глобальный лут-модификатор
`narutoaddon:smelt_burning_drops` (`loot/SmeltBurningDropsModifier`): он жарит, если тело `isOnFire()`,
горит чёрным пламенем **или** убито огненным типом урона (`fire_breath`, `amaterasu`, `fireball`,
`in_fire`/`on_fire`/`lava`/`hot_floor`), и ищет рецепт через `util/Smeltable` (SMELTING → SMOKING →
CAMPFIRE_COOKING), потому что у модовой еды часто нет именно печного рецепта.

## Жарка предметов на полу: поштучно и с бюджетом, а не «весь стак сразу»

`util/GroundCooking` — общая механика для двух огней. `GroundCooking.accrue(current, perPass)` копит
**дробный** бюджет (`cap = max(1, perPass)`, чтобы простой без целей не превращался в мгновенный
залп), `GroundCooking.cook` снимает со стака **по одной единице** и спавнит готовый предмет рядом,
остаток остаётся лежать. Дыхание огня (`FireBreathJutsuAbility#cookDroppedFood`) берёт только еду
(`stack.isEdible() || result.isEdible()`) и разгоняется с 0.2 шт/с (1 за 5 с) на 0 % до 3 шт/с на
100 %; чёрный конус Аматерасу (`AmaterasuAbility#cookDroppedItems`) плавит **любой** предмет с
рецептом и идёт с 3 до 10 шт/с. Оба пульсируют раз в `SMELT_INTERVAL = 10` тиков, а не каждый тик;
кандидаты ищутся через `BreathCone.inJet` (конус + коридор), иначе стопка под ногами ниже угла
конуса и не попадает. Готовка на «тап» (мгновенный пуск) намеренно не делается: темп — свойство
удерживаемого пламени.

## `#forge:is_dense`/`#forge:is_sparse` — это **все измерения**, а не только надмир

Forge определяет эти теги как родительские: `#forge:is_dense/overworld` + optional
`#forge:is_dense/nether` + optional `#forge:is_dense/end` (то же у `is_sparse`). Если пак (у нас —
`RegionsUnexploredForge-0.5.6+1.20.1.jar` и `endergetic-1.20.1-5.0.1.jar`) определяет
`forge:is_dense/end` или `forge:is_sparse/end`, то **любая** структура, у которой в
`worldgen/biome/has_structure/*.json` стоит `#forge:is_dense`, начинает генерироваться в Энде (и так
же с nether-субтегом — в Нижнем мире). Так наши данжи и святыни попали в Энд. Лечение: в тегах
структур использовать только `/overworld`-варианты (`#forge:is_dense/overworld`,
`#forge:is_sparse/overworld`) либо явные теги/биомы. То же правило для будущих структур: перед
добавлением `#forge:is_*` проверить в jar'е Forge, не является ли он родителем с end/nether
субтегами. `#minecraft:is_forest/taiga/jungle/savanna/badlands/hill/mountain/beach` и
`#forge:is_plains/snowy/coniferous/mountain/slope/peak` в паке остаются чисто надмирными.

## Полёт по `mayfly` и двойной прыжок: ванильный double-tap перехватывает второй прыжок

Когда стойка выдаёт `mayfly` (Полёт Сенригана, Тенсейган, Шесть Путей, Печать II, Внешняя броня), ванильный `LocalPlayer#aiStep` сам включает `flying` на второе нажатие прыжка, если оно попало в окно `jumpTriggerTime` (7 тиков после первого). Внешне это «иногда двойной прыжок начинает списывать чакру»: `SenriganFlightAbility.isHoldingUp` видит `flying && !onGround` и списывает 0.3/тик, причём быстрое нажатие уходит в ванильную ветку (`flag9=true`), а медленное — в аддонский double jump. Лечение в `mixin/client/LocalPlayerMixin`: `@Redirect` на `isSwimming()` в ветке переключения полёта (ordinal 2 в `aiStep`) возвращает `true`, когда нажатие реально совершит аддонский двойной прыжок при активном `senrigan_flight`; ветка пропускается, `flag9` остаётся `false`, и срабатывает обычный блок double jump. Полёт включается следующим нажатием прыжка в воздухе после израсходованного двойного прыжка (флаг `doubleJumpSpentInAir` + `mayfly`), как в ванильной ветке, так и в блоке double jump (чтобы не зависеть от окна 7 тиков). Если другой мод тоже сделает `@Redirect` на этот вызов, наш `require = 0` молча отключится — тогда баг вернётся, но клиент не упадёт.

## Шпаргалка из AGENTS.md (перенесено 2026-12-20)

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


