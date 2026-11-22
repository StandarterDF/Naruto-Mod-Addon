# Техники, предметы и оружие

> Часть разбитого справочника (бывший `AGENT_NOTES.md`). Индекс — `notes/README.md`.

Всё ниже — один батч, добавленный после клонов. **Актуальные комбо — только в
`notes/combos.md`** (таблица собирается из `ComboLayout`/`ComboGroup`). Колонка «Комбо» в старой
таблице намеренно убрана: обозначения `C/V/B` в тексте ниже — исторические.

| Техника / предмет | Тип | Расход | Файл |
| --- | --- | --- | --- |
| Кулак чакры | TOGGLE | 0.02 чакры/тик + 1 за блок + 3 за удар | `abilities/utility/ChakraFistAbility.java` + `events/ChakraFistEvents.java` |
| Чакра-щит | INSTANT | вся чакра (мин. 20) | `abilities/jutsus/ChakraShieldAbility.java` + `events/ChakraShieldEvents.java` |
| Второе дыхание | INSTANT | вся чакра (мин. 60), КД 10 мин | `abilities/jutsus/SecondBreathAbility.java` + `events/SecondBreathEvents.java` |
| Регенерация чакрой | TOGGLE | 6 чакры + 1 еда за 2 HP (2 HP/с) | `abilities/jutsus/ChakraRegenerationAbility.java` |
| Рудокоп (Земля) | INSTANT | 10 чакры + 4 за каждый сломанный блок (нужна кирка в руке) | `abilities/jutsus/OreExcavationJutsuAbility.java` |
| Широкий прокоп (Земля) | TOGGLE | 2 чакры за каждый доп. блок (нужен инструмент в руке) | `abilities/jutsus/WideDigAbility.java` + `events/WideDigEvents.java` |
| Земляная стена (Земля) | CHANNELED | 0.5 чакры/тик, тап — 5, КД 3 с | `abilities/jutsus/EarthWallJutsuAbility.java` + `world/EarthWallSavedData.java` + `events/EarthWallEvents.java` |
| Чутьё руды (Земля) | INSTANT | 30 чакры, КД 30 с | `abilities/jutsus/OreSenseAbility.java` + `network/s2c/ClientboundOreSensePacket.java` + `client/ClientOreSenseData.java` + `client/renderer/OreSenseRenderer.java` |
| Костер (Огонь) | INSTANT | 20 чакры (нужно смотреть на бревно) | `abilities/jutsus/CampfireJutsuAbility.java` |
| Огненное Дыхание (Огонь) | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/FireBreathJutsuAbility.java` |
| Водяное Дыхание (Вода) | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/WaterBreathAbility.java` |
| Ветряное Дыхание (Ветер) | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/WindBreathAbility.java` |
| Дыхание Роста (Дерево) | CHANNELED | 0.5 чакры/тик + 10 за каст | `abilities/jutsus/WoodBreathAbility.java` + `abilities/jutsus/AbstractBreathAbility.java` |
| Расенган | CHANNELED | 0.6 чакры/тик | `abilities/jutsus/RasenganJutsuAbility.java` |
| Расенсюрикен | CHANNELED | 1 чакры/тик + 25 за бросок | `abilities/jutsus/RasenshurikenJutsuAbility.java` + `entity/jutsuprojectile/RasenshurikenJutsuEntity.java` |
| Восемь врат | CHANNELED | 25 чакры + 15 стамины за врата (тап — открыть следующее); удержание последней клавиши — закрыть (врата 1–7, бесплатно) | `abilities/jutsus/EightGatesAbility.java` |
| Камуи | CHANNELED | 40 чакры шаг / 1.5 за тик + 30 за затяг | `abilities/jutsus/KamuiJutsuAbility.java` + `events/KamuiEvents.java` |
| Фазовое тело Камуи | TOGGLE | 0.4 чакры/тик | `abilities/jutsus/KamuiPhaseAbility.java` + `events/KamuiEvents.java` |
| Сбор природной энергии | CHANNELED | бесплатно, только стоя и не в Режиме Мудреца; 0.10→0.35/тик по освоению | `abilities/jutsus/SenjutsuChargingAbility.java` |
| Режим Мудреца | INSTANT | 50 сенин-маны на вход, 0.1/тик; лок на вход 3 мин → 30 с (выбило) / 15 с (сам снял) | `abilities/jutsus/SageModeAbility.java` |
| Гендзюцу | INSTANT | 35 чакры, КД 10 с | `abilities/jutsus/GenjutsuJutsuAbility.java` + `events/GenjutsuEvents.java` |
| Чувство чакры | CHANNELED | удержание — 0.3 чакры/тик; тап — ночное зрение за 1 чакру/с | `abilities/jutsus/ChakraSensingAbility.java` + `network/s2c/ClientboundSensingPacket.java` + `client/ClientSensingData.java` + `client/gui/SensingGUI.java` |
| Возврат клонов | INSTANT | 30 чакры, КД 5 с | `abilities/jutsus/CloneRecallAbility.java` |
| Хенге | INSTANT | 30 чакры, КД 5 с | `abilities/jutsus/HengeJutsuAbility.java` + `client/renderer/HengeRenderEvents.java` |
| Чакра-нить | CHANNELED | 0.25 чакры/тик | `abilities/jutsus/ChakraThreadAbility.java` |
| Сцепление чакрой | CHANNELED | 0.15 чакры/тик | `abilities/jutsus/ChakraAdhesionAbility.java` + `client/ClientAdhesionHandler.java` |
| Адаптация тела | TOGGLE | 0.2 чакры/тик, в лаве 0.5 | `abilities/jutsus/BodyAdaptationAbility.java` |
| Дымовая завеса | INSTANT | 25 чакры, КД 20 с | `abilities/jutsus/SmokeScreenAbility.java` + `entity/SmokeCloudEntity.java` + `events/SmokeScreenEvents.java` |
| Питание чакрой | CHANNELED | удержание копит запас еды из инвентаря; тап включает/выключает плавное питание из запаса | `abilities/jutsus/ChakraFeedingAbility.java` |
| Подавление звука | TOGGLE | 0.2 чакры/тик | `abilities/jutsus/SilenceAbility.java` + `mixin/common/GameEventDispatcherMixin.java` + `events/SilenceEvents.java` |
| Походный сундук | INSTANT | бесплатно | `abilities/jutsus/StorageChestAbility.java` + `menu/SupplyChest*.java` |
| Чакра-печать | предмет | 1 за призыв клонов | `NarutoItems.CHAKRA_SEAL` |
| Печать рабочего | режим клонов | бесплатной печати нет; 75 чакры за призыв | `entity/WorkerJob.java` + `entity/ai/WorkerBlockGoal.java` |
| Чакра-батарея | предмет | хранит 500, привязка к первому владельцу; сама питает поддерживающие техники | `item/ChakraBatteryItem.java` |
| Рамен | предмет (еда) | — | `NarutoItems.RAMEN` |
| Самехада / Кубикирибочо | оружие | — | `item/ComboSwordItem.java` + `events/ComboSwordEvents.java` |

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
* **Широкий прокоп** (`WideDigAbility`, TOGGLE) — стойка, которая расширяет **каждый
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
* **Чутьё руды** (`OreSenseAbility`, INSTANT) — импульс на 3–6 секунд: сервер один раз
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
* **Земляная стена** (`EarthWallJutsuAbility`, CHANNELED) — поднимает из земли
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
* **Костер** (`CampfireJutsuAbility`, INSTANT) — поджигает **бревно под прицелом** и ставит на
  его место `Blocks.CAMPFIRE` с `LIT = true` и `FACING` по направлению кастера (как будто поставленный
  рукой), плюс `FLINTANDSTEEL_USE` и частицы `FLAME`/`LARGE_SMOKE`. Блок ищется лучом
  `Targeting.lookedAtBlock(player, REACH = 8)` (по коллайдерам, сквозь стены не видит), а целью служит
  тег `#minecraft:logs_that_burn`, а не `#minecraft:logs`: варпед-стебель в костёр не превратится.
  Горит **одно бревно за каст** — ствол «догорает» кастами, если вести прицелом. Проверка бревна
  стоит в `handleCost` **до** списания чакры, поэтому промах (листва, стена, воздух) отказывает
  сообщением `jutsu.fail.campfire.notlog` и не стоит ничего; `performServer` ищет блок **заново**
  (между ценой и эффектом кастер мог отвернуться). `setBlockAndUpdate` сам создаёт block entity костра,
  поэтому костёр настоящий: светит, готовит еду и обогревает. Актуальное комбо — `3323` (см. `combos.md`).
* **Огненное Дыхание** (`FireBreathJutsuAbility`, CHANNELED) — струя жгучей чакры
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
  * **Водяное Дыхание** — ничего не жжёт: существам гасит огонь
    (`clearFire`), чуть отталкивает и **мочит сухую губку** (`SPONGE` → `WET_SPONGE`), тушит
    `FIRE`/`SOUL_FIRE` (`removeBlock`) и гасит зажжённый `CampfireBlock` (`LIT = false`). Зеркало
    огня: тот сушит мокрую губку, этот мочит сухую.
  * **Ветряное Дыхание** — **без вреда**: сдувает живых (`Entity#push` по
    направлению взгляда + `PUSH_LIFT`, `hurtMarked`), сильнее и дальше с освоением, и убирает
    мусор в конусе — `COBWEB`, `VINE`, `TRIPWIRE` уходят через `destroyBlock(pos, true)` (паутина
    роняет нить). Частота касаний выше (`PUSH_INTERVAL = 10`), иначе толчок был бы вялым.
  * **Дыхание Роста** — **костная мука**: каждый блок конуса, который
    `instanceof BonemealableBlock` и проходит `isValidBonemealTarget`/`isBonemealSuccess`, растёт
    через `performBonemeal`; существ не трогает. Кап `MAX_GROWTHS = 4` за импульс, иначе одно
    дыхание могло бы разом вырастить лес на склоне.
* **Расенган** — CHANNELED: `handleCost` жжёт 0.6 чакры/тик, `handleChannelling` рисует шар у руки,
  `performServer` получает число продержанных тиков и бьёт по площади спереди. Тап (< 20 тиков) —
  пшик, 60 тиков — максимум (урон 4→16, вылет 0.8→1.8). Дальше тиков больше — урон не растёт.
* **Расенсюрикен** (`RasenshurikenJutsuAbility`, CHANNELED) — тот же расенган, но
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
  действия, тип CHANNELED. **Тап** (и вообще `performServer` с
  `ticksActive < RELEASE_HOLD_TICKS = 10`) открывает следующее окно за `25` чакры + `15` стамины;
  **удержание последней клавиши** (`B` — третьего знака комбо; клиент вообще начинает канал только
  после `NarutoConfig.jutsuKeybindHoldThreshold = 15` тиков удержания) закрывает все открытые врата.
  Закрытие делает `handleChannelling`: при `ticksChanneled >= RELEASE_HOLD_TICKS` он зовёт `seal` и сам
  снимает канал (`setCurrentlyChanneledAbility(player, null)`), поэтому эффекты падают в момент
  срабатывания удержания, а не когда клавишу отпустят. Тап всегда значит «открыть»: проверка и оплата
  открытия живут в `performServer`, а `handleCost` лишь отсеивает тап без чакры/стамины и каст при
  `gateCount >= MAX_GATES` (в канале он бесплатен по тикам, иначе цена списывалась бы каждый тик).
  Отдельной `GateReleaseAbility` больше нет — класс удалён, а `jutsu.fail.gates_none` /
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
* **Фазовое тело Камуи** (`abilities/jutsus/KamuiPhaseAbility.java`, TOGGLE) — **отдельная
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
* **Чакра-нить** (`ChakraThreadAbility`, CHANNELED, 0.25 чакры/тик) — прицельный граппл.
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
* **Сцепление чакрой** (`ChakraAdhesionAbility`, CHANNELED, 0.15 чакры/тик,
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
* **Адаптация тела** (`BodyAdaptationAbility`, TOGGLE, конфиг `adaptationEnabled`) —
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
* **Дымовая завеса** (`SmokeScreenAbility`, INSTANT, 25 чакры, КД 20 с, конфиг
  `smokeEnabled`) — облако-сущность `SmokeCloudEntity` на 8 с, которое скрывает **всех** внутри,
  свой и чужой. Мобы внутри теряют цель (`setTarget(null)` раз в 5 тиков) и **не могут взять новую**:
  это не гонка гола с облаком, а отказ на источнике — `events/SmokeScreenEvents` отменяет
  `LivingChangeTargetEvent`, пока моб в дыму (сброс цели в `null` пропускается всегда, иначе моба
  нельзя было бы отпустить). Игрокам, кроме кастера, вешается `DARKNESS` (флаг
  `smokeBlindPlayers`, чтобы на PvP-сервере можно было оставить дым только для мобов). Облако —
  чистая сущность без модели: `SmokeCloudRenderer` пустой (нужен лишь чтобы у типа был
  зарегистрированный рендерер), клиент рисует `LARGE_SMOKE` частицами в своём `tick`. Это **не
  подмена** (та меняет местами с бревном) и **не гендзюцу** (то одна цель и перенаправление).
* **Питание чакрой** (`ChakraFeedingAbility`, CHANNELED) — две половины.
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
* **Подавление звука** (`SilenceAbility`, TOGGLE, 0.2 чакры/тик, конфиг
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
* **Походный сундук** (`StorageChestAbility`, INSTANT) — **не блок и не привязан к клонам**:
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
  (`AbilityUnlocks#hasSenjutsu`). Выключение всей ветки — `sageModeEnabled`. Копит `SenjutsuChargingAbility` (CHANNELED): **0.10/тик на нулевом освоении и 0.35/тик на полном** (`Mth.lerp` по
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
  пополнялся бы быстрее, чем тратится, и режим становился вечным. Тратит `SageModeAbility` (INSTANT): вход требует 50, дальше `DRAIN_PER_TICK = 0.02`,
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
  выдаётся. **Повторный каст закрывает режим** (то же), а `logInChat` выключен: вход/выход не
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
* **Гендзюцу** (`GenjutsuJutsuAbility`, INSTANT, 35 чакры, КД 10 с) — цель берётся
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
* **Переселение разума** (`MindTransferAbility`, CHANNELED-зарядка без upkeep'а, 35 чакры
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
  и `FlightHelper` — мод `identity-2.9.2`.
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
* **Чувство чакры** (`ChakraSensingAbility`, CHANNELED) — одна техника, два чтения по способу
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
* **Возврат клонов** (`CloneRecallAbility`, INSTANT, 30 чакры, КД 5 с) — собирает всех **своих**
  клонов (`isOwnedBy`, кроме медитирующих) в радиусе `CALL_RANGE=256` обратно к кастеру: ищет свободное
  место кольцами вокруг него (`findAll`-цикл `findArrival` с `noCollision`), телепортирует, гасит навигацию
  и цель. Клон в **незагруженном** чанке не находится (сущности там нет) — зов дотягивается лишь до
  загруженного мира. Актуальное комбо — `1133` (см. `combos.md`); прежнее `132` занято водяной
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
* **Хенге** (`HengeJutsuAbility`, INSTANT, 30 чакры, КД 5 с) — личина на 1 минуту. Цель —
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
