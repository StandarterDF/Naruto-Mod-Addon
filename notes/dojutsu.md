# Додзюцу (глаза)

> Часть разбитого справочника (бывший `AGENT_NOTES.md`). Индекс — `notes/README.md`.

Шесть глаз (Шаринган, Бьякуган 2.0, Риннеган, Сенриган, Тенсейган, Дхарма), все — **стойки** (`TOGGLE`) на общей базе `abilities/jutsus/AbstractDojutsuAbility`:
цена за тик через `masteryCost`, освоение по времени (`recordMasteryCredit`), список `EYES`, а
открытие любого глаза закрывает остальные (`closeOtherEyes`) и снимает их бонус (`clearEyeBonus`).
Клиентских рендеров глаз нет — синкается только состояние (`toggleAbilityData`). Свиток тира 3
обязателен только для самого глаза (`Skill.SCROLL_GATED` → `ability:sharingan/byakugan`);
ветка `JOUGAN` и `scroll_jougan` удалены в переработке Бьякугана;
активы покупаются узлами без свитка.

**Актуальные комбо глаз и их техник — только в [`combos.md`](combos.md).** Ниже — механика,
цены и файлы; старые таблицы с комбо вроде `1223`/`2322`/`3233` устарели и удалены.

Глаза и пространственные режимы — в каталоге режимов:
[04](modes/04-sharingan-and-rinnegan.md), [05](modes/05-byakugan-dharma-tenseigan.md),
[06](modes/06-senrigan-and-space.md) (см. `modes/README.md`).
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
  печать в первом тике канала (и в тапе): **процент от максимума чакры**, `OPENING_SHARE = 0.5` без
  освоения и `0.25` на полном (`openingCost`), плюс `CHAKRA_PER_TICK = 2.0` за каждый тик канала.
  Отдельного `RELEASE_COST` больше нет (иначе после честно оплаченного удержания шар мог не
  построиться из-за пустой полоски). КД — `60 с` без освоения и `30 с` на полном, своей кривой
  (`registerCooldown`), без скидки дерева и без пятой части от Шести Путей; ставится в
  `performServer` после реально построенного шара. Флаг `narutoaddon:chibaku_opened` не даёт базовому
  циклу построить шар из отказа (КД/не хватило чакры): шар строится только если первый тик оплачен.
  Цель — земля под прицелом (`aimPoint`, до 48 блоков). Освоение — по тикам
  (`MASTERY_CREDIT_PER_TICK`), `recordMastery` пуст.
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
  а не ротация. **Перезарядка принадлежит тапу:** `getCooldown() = 400` тиков регистрируется только в
  `performServer` при `ticksActive < 0`, а `handleCost` спрашивает КД только при `chargeAmount < 0`;
  удержание (дыхание) идёт без КД и платит по 2 чакры за тик. **Удержание упирается в блок:** луч
  считается до первого блока
  (`ClipContext.Block.COLLIDER`), поток частиц обрывается на нём, а конус живых ограничен этой длиной
  и вдобавок фильтруется `canSee` (отдельный луч от глаза до глаз цели). Раньше конус был всегда на
  24 блока и без проверки стен, поэтому пламя, наведённое на печку, поджигало мобов за ней и за
  стенами. **Печки:** в момент поджога `AmaterasuEvents#heatFurnaces` обходит все
  `AbstractFurnaceBlockEntity` в радиусе 8 блоков от жертвы и кладёт их позиции в
  `FURNACE_BOOSTS` (per world instance, `BlockPos → FurnaceBoost`; ключ — сам `ServerLevel`,
  карта очищается на `LevelEvent.Unload`), а `AmaterasuEvents#onLevelTick`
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
  **Взор Сенригана** — это **вселение**, а не обзор: `Targeting.lookedAtEntity` ищет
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
  **Полёт Сенригана** (`SenriganFlightAbility`, TOGGLE 0.3 чакры/тик) — отдельная техника:
  нужен **любой** открытый глаз (`AbstractDojutsuAbility#anyEyeActive`), `mayfly`/`flying`
  запоминаются в `narutomod:senriganFlight` и возвращаются `release` (вызывается из
  `handleAbilityEnded`, `PlayerEvents` на смерть и `NinjaCapabilityHandler#playerClone`), поэтому
  креатив сохраняет крылья, а выживание их не получает. Освоение — по времени удержания.
  Конфиг — `dojutsu.senriganEnabled`.
  **Новый набор Сенригана (пассивки работают только при открытом глазе, `ToggleState.isActive(ninjaData, "senrigan")`).** Пассивки: отмена судьбы (`events/SenriganFateEvents` — раз в 30 минут смертельный удар отменяется), симпатия торговцев (`events/SenriganTradeEvents` — любой торговец отдаёт товар за 1 предмет, пока глаз открыт), взгляд удачи (`events/SenriganLuckEvents` + `mixin/common/SenriganFortuneMixin` — Fortune III и Looting III), зрение ловушек (`events/SenriganTrapEvents` — подсветка ловушек/растяжек). Техники: **Импульс глубины** `senrigan_pulse` (INSTANT, `abilities/jutsus/SenriganPulseAbility` — переиспользует `ClientboundRevealPacket`/`ClientRevealData`/`ClientRevealRenderer`, KIND_MECHANISM), **Взгляд странника** `senrigan_freecam` (TOGGLE, `SenriganFreecamAbility` + `mixin/client/FreecamCameraMixin`), **Метка судьбы** `senrigan_deathmark` (TOGGLE, `SenriganDeathmarkAbility` + `events/SenriganDeathstepEvents` — при смерти с открытым глазом ставит бревно-метку), **Шаг судьбы** `senrigan_deathstep` (INSTANT с КД, `SenriganDeathstepAbility` — перенос к метке, гейт `ability:chakra_marker`), **Власть над Миром** `senrigan_world` (INSTANT, `SenriganWorldDominionAbility` + `events/SenriganWorldDominionEvents` + `client/gui/WorldDominionScreen`, пакеты `ServerWorldDominionPacket`/`ClientboundWorldDominionPacket`; время 300 чакры, погода 500). HUD «Анализ угрозы» — `client/SenriganThreatOverlay`. Новые свитки — `SCROLL_SENRIGAN_PULSE/FREECAM/DEATHMARK/DEATHSTEP/WORLD`, лут — `data/narutoaddon/loot_modifiers/scrolls_tier2.json`. Строки — `naruto.skill.senrigan_*` и `jutsu.senrigan.*` в обоих lang-файлах.
  **Симпатия торговцев (24.11.2026).** Пока Сенриган открыт, правый клик по **любому** `Merchant` —
  жителю, странствующему торговцу, Goblin Trader / Vein Goblin (Goblin Traders), Stoneborn (Undergarden),
  Ribbit, Stratling (Legendary Monsters), Red Merchant (Supplementaries) — ставит каждому офферу цену A
  в 1 предмет. Это `SenriganTradeEvents`, событие `PlayerInteractEvent.EntityInteract`; цель проверяется
  как `Merchant`, а не `AbstractVillager`, поэтому покрыт и Red Merchant со своим `RedMerchantMenu`
  (он не открывает `MerchantMenu`). Учитывается только базовая цена: `demand`/`priceMultiplier` в
  `getCostA()` остаются, у обычных офферов demand = 0.
  Скидка «сдаётся назад»: `SenriganTradeEvents` помнит диффы каждого оффера и откатывает их, когда у
  торговца снова пусто `getTradingPlayer()` (грейс 2 тика на открытие окна; если торговля не открылась,
  грейс истекает и цены возвращаются). Ванильного `Villager` не трогаем — он сам обнуляет
  `specialPriceDiff` в `stopTrading`, иначе после закрытия можно было бы вернуть геройскую скидку.
  Освоение/КД на пассивку не влияют — плата только за открытый глаз (0.3 чакры/тик), конфиг —
  `dojutsu.senriganEnabled`.
  **Доработки Сенригана (после 05.11.2026).** HUD «Анализ угрозы» больше не берёт надетую экипировку:
  `events/SenriganThreatEvents` раз в 20 тиков читает **судьбу** каждой живой сущности в 32 блоках —
  **один** детерминированный ролл лут-таблицы (`LootTable#getRandomItemsRaw`, seed из `entity.getUUID()`,
  кастер передаётся киллером ради looting, глобальные лут-модификаторы не запускаются). Это не превью:
  стеки запоминаются в `FATE` (по UUID, живут 5 минут, кап 2048), уходят пакетом
  `network/s2c/ClientboundThreatDropsPacket` → `client/ClientThreatDrops`, и **эти же стеки** становятся
  дропом, когда моб умирает от руки кастера, прочитавшего судьбу (`LivingDropsEvent`, `LOWEST`: список
  заменяется). Убил кто-то другой или судьба не читалась — обычный дроп. Пустой ролл судьбу не создаёт.
  `client/SenriganThreatOverlay` рисует билборд **над головой моба** в мировых координатах (образец —
  `ByakuganReadOverlay`, но **без** `ByakuganPostEffect`), под каждой иконкой лута подписан `xN`, и
  пропускает карточку, если
  `mc.level.clip(ClipContext.Block.COLLIDER)` упёрся в блок раньше моба. Обещание сдерживается **в самом
  ролле лута**: `mixin/common/LootTableFateMixin` отдаёт судьбу с головы приватного
  `LootTable#getRandomItems(LootContext)`, поэтому тело ролла (генерация, сплиттер, глобальные
  модификаторы) не выполняется вовсе, и всё, что читает ролл
  дальше — ванильный спавн, телекинез из сборки, сборщик клонов — видит одни и те же стеки. Убийство
  клоном тоже сдерживает судьбу: `ShadowCloneEvents` кладёт этот дроп в мешок клона (источник удара
  читается первым, kill credit — вторым). Актуальное комбо «Уклонения» —
  `3121` (тап, при открытом Сенригане; см. `combos.md`).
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
* **Поглощение Момошики** (**канал** 0.2 чакры/тик, `canActivateBelowMinCharge() → false`,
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


## Бьякуган 2.0, Дхарма и Тенсейган

Переработка додзюцу: Джоуган удалён полностью, вместо него — три взаимоисключающие ветки-глаза на
базе `AbstractDojutsuAbility#eyes()` (список глаз: `SharinganAbility`, `ByakuganAbility`,
`RinneganAbility`, `SenriganAbility`, `TenseiganAbility`, `DharmaEyeAbility`). Открытие одного глаза
закрывает остальные (`closeOtherEyes`) и снимает их бонус (`clearEyeBonus`). Каждая ветка — 12 техник
(36 всего) + пассивки, все гейтятся базовым глазом через `AbilityUnlocks.BASE_REQUIREMENTS`
(`ability:byakugan` / `ability:dharma_eye` / `ability:tenseigan`). Комбо — только цифры 1–3. Часть техник
собрана в группы (базовое комбо × 3 модификатора click/shift/hold), часть владеет отдельным комбо —
см. таблицы ниже. Освободившиеся 5-значные комбо заняли 10 перенесённых техник (см. ниже).


| Ветка | Базовый глаз (комбо) | SkillBranch | Зависимость |
| --- | --- | --- | --- |
| 1. Бьякуган | `byakugan` (`313`, click) | `BYAKUGAN` | — |
| 2. Дхарма (Додзюцу Дхармы) | `dharma_eye` (`322`, стойка) | `DHARMA` | независима |
| 3. Тенсейган | `tenseigan` (`331`, click) | `TENSEIGAN` | гейтится узлом `tenseigan_eye`, база `ability:byakugan` |

Джоуган удалён полностью. Три его техники перенесены: `dimension_step` переписан в порталы «Врата»
(группа `3121`, shift), `sewing_pocket` (группа `3121`, тап), `sewing_lock` (группа `3121`, удержание).
Удалены классы `JouganAbility`,
`JouganPhaseAbility`, `JouganStasisAbility`, `JouganUnweaveAbility`, `ChakraSeverAbility`,
`ChakraShearAbility`, `StructureCutAbility`, `SealPortalAbility` и `events/JouganEvents`;
`events/JouganExtraEvents` вычищен и переименован в `events/SewingEvents`. Удалены `SkillBranch.JOUGAN`,
узлы `jougan_*`, `scroll_jougan`, `NarutoConfig.jouganEnabled`, lang-ключи `jougan*`.


### Бьякуган: как это работает
(`handleCost`), а меню отказывает заранее через `canStartToggle`. Каждый взмах рукой (в т.ч. по воздуху)
даёт волну: `events/JukenEvents` ловит `swingTime == 1` в `LivingTickEvent` и выбрасывает
`TravellingArcEntity(KIND_JUKEN)` — плавную летящую дугу, как у «Вакуумного клинка» и «Разреза травы»
(`WAVE_RANGE = 5.0`, полуугол `15°` = полный раствор `30°`). Волна несёт **урон руки**:
`ATTACK_DAMAGE × (0.2 + charge² × 0.8)`, дальше удар идёт обычным `LivingHurtEvent`, поэтому бонусы
Мягкого кулака применяются ровно один раз. Тело, которое рука уже задела этим взмахом, волна пропускает
(`exemptId` в сущности, метка `narutoaddon:juken_hit_target`/`_at` на игроке) — двойного урона нет.
Заряд запоминается в момент удара рукой (`narutoaddon:juken_hit_charge`): ванильный `Player#attack`
сбрасывает тикер замаха в самом конце, и волна, посчитанная через два тика, иначе получила бы ноль.
Метки руки ставит **только удар рукой**: удар самой волны идёт через тот же `LivingHurtEvent`, но
`TravellingArcEntity#isWaveBlow()` говорит хукам, что это волна, иначе следующая волна считала бы
последнюю цель прошлой волны «уже ударенной рукой» и проходила её без урона.
Попадание волны по высоте считается **от фронта**, а не от глаз: при горизонтальном прицеле фронт идёт
на `0.4` ниже глаз, при взгляде вниз/вверх — по наклону прицела, и тело принимается, если фронт пересекает
его коробку (запас `JUKEN_FRONT_SLACK = 0.6`). Проверка от глаз (`1.6 + половина роста`) отбрасывала тела
на несколько блоков ниже/выше, хотя нарисованный фронт проходил через них.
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
  `tools/gen_byakugan_veins.py`, только stdlib) после хотбара, с пульсацией альфы; центр текстуры прозрачный.

### Закрытие глаза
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

### Дхарма: гейт глаза
`ComboGroup` его не знает и базовый обработчик кастует `dharma_eye` напрямую. Без открытого глаза ни одна
техника ветки не стартует: `abilities/EyeRequirement` держит таблицу «техника → глаз» (9 техник: `size_shift`,
`dimension_step`, `dimension_banish`, `sewing_pocket`, `sewing_lock`, `armor_collapse`, `space_drill`,
`black_rod_throw`, `cube_summon`) и проверяется в **трёх** местах: `CastGate#allows` (это путь клавиш:
базовый обработчик кастует через `AbilityProxy`, а значит через `CastGate`; комбо вне `ComboGroup`, например
`dharma_eye` (`322`), идут только так), `ServerAbilityActivatePacket` и `ServerAbilityChannelPacket` (у канала
проверка не применяется к `STOP` и `MIN_ACTIVATE`, чтобы отпускание и отмена не залипали). Закрытие глаза
(`DharmaEyeAbility#handleAbilityEnded`) обрывает уже запущенный канал ветки и передаёт ему `HandleEnded` с
накопленным числом тиков, а также выключает запущенные стойки ветки.


### Размер (`size_shift`)
аддона (каст из меню) и базовой капабилити (каст клавишами), и `getToggleAbilityData().contains(...)`
видит лишь один из них. `ToggleState` читает оба, `deactivate` снимает стойку из обоих.

`size_shift` — **одна** техника размера, а не три формы: это канал (`3321`, тап группы Дхармы). Удержание
открывает «циферблат» — колесо мыши меняет рост 0.5–5.0 (`ServerboundSizeScrollPacket`, состояние =
`getCurrentlyChanneledAbility`), отпускание оставляет размер, а **тап** приходит как `MIN_ACTIVATE`
(`ticksActive == -1`) и возвращает обычный рост бесплатно. Урон и скорость растут
с ростом: `MOVEMENT_SPEED = sqrt(scale)`, `ATTACK_DAMAGE = (scale-1)*2`; камера от третьего лица в
`mixin/client/CameraSizeMixin` отъезжает пропорционально размеру.

Масштаб тела — это не только циферблат: морф вселения добавляет рост тела моба
(`util/MorphScale` — сервер берёт его из `MindTransferManager`). Наружу уходит **одно
комбинированное число** `ClientboundSizePacket(entityId, scale)` — кастеру и всем, кто его трекает,
а также повторно в `PlayerEvent.StartTracking`. Клиент хранит его **по entity id** (`ClientSizeData`) и
применяет к хитбоксу и высоте глаз (`mixin/common/PlayerDimensionsMixin` — для всех игроков) и к модели
(`mixin/client/PlayerRendererScaleMixin`); кэш чистится на logout и смене измерения (entity id другого
уровня). `MorphScale.of` на клиенте остаётся 1: второе слагаемое уже внутри пакета.

**Доля здоровья** (`EntitySize.HEALTH_SHARE_KEY`, 0..1) переживает релог. Она записывается при смене
размера, раз в 40 тиков, пока тело увеличено (игрок не в морфе), и на logout (priority `LOWEST`, уже
после `MindTransferManager#abort`), а на login читается только для неродного размера: файл читает HP по
обычному максимуму 20, поэтому выросшее тело иначе входило бы с 20/100. Перезаход не лечит и не калечит —
доля всегда описывает ту полосу, с которой игрок вышел. На смерти (`PlayerEvent.Clone`, `wasDeath`)
тело сохраняет размер и получает полную полосу нового максимума.


### Пассивные системы и их файлы

Ветка 1 (Бьякуган):
* `mechanic:anatomical_scale` — счётчики убийств по типу моба, урон Мягкого кулака до ×5.
  Файлы: `capabilities/scale/AnatomicalScale.java` + `events/AnatomicalScaleEvents.java`.
* `mechanic:enemy_chakra_pool` — скрытый пул чакры у любой `LivingEntity`, пороги дебаффов 75/50/25/10/0 %.
  Файлы: `capabilities/enemychakra/EnemyChakra.java` + `events/EnemyChakraEvents.java`.
* `mechanic:surgical_extraction` — копание с зажатым **Shift** = шёлковое касание: блок падает целиком,
  без износа инструмента и без опыта. Работает пустой рукой и подходящим инструментом (проверка
  `ItemStack#isCorrectToolForDrops`), Бьякуган должен быть открыт. Обычная копка без Shift не меняется.
  Описание-подсказка висит под строкой самого Бьякугана в меню (`byakugan.surgical_hint`).
  Файлы: `events/SurgicalExtractionEvents.java`.

Ветка 2 (Дхарма):
* `mechanic:dharma_wheel` — адаптация к типу урона, −50 % повторно.
  Файлы: `capabilities/dharma/DharmaWheel.java` + `events/DharmaWheelEvents.java`.
* `mechanic:sukunahikona_aura` — снаряды (стрелы, фаерболы гаста/ифрита) исчезают.
* `mechanic:space_hack` — открытие контейнеров под цельным блоком.
  Файлы: `events/SpaceHackEvents.java`.
* Размер (микро/макро/сдвиг) — `abilities/jutsus/AbstractSizeAbility.java` + `events/SizeEvents.java` +
  `capabilities/size/EntitySize.java` + `network/s2c/ClientboundSizePacket.java` +
  `mixin/common/PlayerDimensionsMixin.java` + `mixin/client/PlayerRendererScaleMixin.java`.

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
  шумовая текстура с прокруткой UV по игровому времени; текстура генерируется `tools/make_mode_aura.py`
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
  `jutsu.fail.tenseigan.no_orbs`. «Уклонение» Сенригана — группа `3121`, тап (см. `combos.md`).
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
  `tools/make_tenseigan_orb.py`), цвет вершин бирюзовый `(0.36, 1.0, 0.92)`, два прохода — тусклая
  внешняя оболочка и яркое ядро. Частицы-искры из `TruthOrbEvents#onPlayerTick` убраны (тик удалён),
  остался только всплеск `END_ROD` при закрытии урона сзади. `TruthSeekerOrbModel.renderSphere`
  получил перегрузку с цветом и альфой.

### Порталы «Врата» (dimension_step)

Переписанный `dimension_step` (`DimensionStepAbility`) использует порталы:
`DharmaCubeChunkGenerator` + `data/narutoaddon/dimension/dharma_cube.json`. Порталы ведут в
измерение-куб Дхармы.

### Грабли

* `Player#getDimensions` и `getStandingEyeHeight` масштабирует `PlayerDimensionsMixin`, модель —
  `PlayerRendererScaleMixin` (оба работают для всех игроков). `ClientboundSizePacket(entityId, scale)`
  рассылается `TRACKING_ENTITY_AND_SELF` и повторно в `StartTracking`; клиент хранит масштаб по entity
  id в `ClientSizeData` и очищает его на logout/смене измерения. Старый вариант «только владельцу, без
  id» оставлял чужие тела нормального роста и с нормальным хитбоксом.
* `LivingEntityJumpingAccessor` используется вместо рефлексии для прыжка.
* Порталы — `DharmaCubeChunkGenerator` + `data/narutoaddon/dimension/dharma_cube.json`.
* `SewingEvents` (бывший `JouganExtraEvents`) — содержит код `SewingPocket`/`SewingLock`/`DimensionStep`.
