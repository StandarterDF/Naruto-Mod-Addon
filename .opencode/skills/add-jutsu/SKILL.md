---
name: add-jutsu
description: Добавить новую технику/Ability в аддон Naruto — класс, реестр NarutoAbilities, комбо в ComboLayout, гейт AbilityUnlocks, узел дерева, освоение и КД, тип урона, пакеты, сущности и рендер. Использовать, когда просят «добавить технику X», «новая додзюцу/стихия/активизация», «портировать технику из 1.11.0», «добавить ability».
---

# Новая техника (jutsu)

Все пути ниже — от корня репозитория. Базовый пакет — `src/main/java/com/sekwah/narutoaddon/`.

## 0. Перед началом

Прочитать: `notes/techniques.md`, `notes/combos.md` (актуальная раскладка),
`notes/progression.md` (чакра/освоение), `notes/pitfalls.md`; для додзюцу — `notes/dojutsu.md`;
для синхронизации — `notes/data-sync.md`. Поведение базового мода сверять по
`E:\DefaultDF\Programming\Qwen\Projects\_naruto_sources\base_sources_narutomod-1.8.1\`, не по
`javap`. **Не копировать код/ресурсы из `NarutoMod-1.20-1.11.0-deobf.jar`** — только изучать
поведение как ориентир; новый контент пишется в `narutoaddon`.

## 0.1 Сначала — что уже есть

**До того как писать новый код, изучи кодовую базу и посмотри, что в ней уже есть.** Почти любая
«новая» техника сводится к готовой системе: аура режима, заряд на предмете, синк поля, кулдаун
по игроку, фильтр союзников. Дубль расходится с оригиналом через пару правок. Быстрый индекс —
[`notes/reuse.md`](../../../notes/reuse.md): там таблица «что нужно → где лежит → как
переиспользовать», устройство аур и требования к режимам. Читай её до реализации, а не после.

Если задача — режим/покров/трансформация, помни:

* **Аура нужна почти всегда.** Новый режим добавляется строкой в `ModeAura` (код + цвет) и
  проверкой состояния в `ModeAura.codeOf` либо (если состояние на предмете) в
  `AuraBroadcast#codeOf` и `ModeAuraLayer#resolveFor`. Новый рендер писать не нужно.
* **Эффекты зелий на режимах — плохой дефолт: иконки мешают обзору.** Бери минимум (1–4), и
  только то, что реально следует из лора. Частицы выключай (`visible = false`), иконку оставляй
  только ключевым эффектам: `new MobEffectInstance(effect, ticks, amp, false, visible, showIcon)`.
  Лучше заменить эффект своим кодом (модификатор атрибута, хук урона, реген чакры) — тогда HUD
  чистый совсем.
* **Выдавай эффект минимум на 20 секунд (400 тиков) и обновляй, пока режим активен; при выходе —
  снимай.** Короткие выдачи (1–5 с) заставляют клиент моргать эффектом; **ночное зрение** мигает
  особенно заметно, и режим выглядит сломанным. Подробнее — `notes/reuse.md`, раздел про режимы.
* **Сила — по лору, не по соседям.** Сначала что персонаж/предмет делает в первоисточнике, потом
  1–3 эффекта под это; таблица ориентиров по силе режимов — в `notes/reuse.md`.

## 0.5 Баланс и вопросы ДО реализации

**Прежде чем писать код, уточни у пользователя** (инструмент `question`), если из задачи не
следуют: тип активации, цена (чакра/стамина/HP), КД, гейт доступа, урон/длительность,
нужна ли опция отключения и свиток. Не угадывай числа «похоже на соседнюю технику» —
баланс решает владелец.

Правила баланса:

* **Техника не должна ощущаться медленной.** Огромный КД — исключение, и только с обоснованием
  (по-настоящему финальный/меняющий мир эффект). Сначала сравнение: ориентируйся на КД и цену
  ближайших техник (`cooldown_report.py` показывает таблицу).
* **Цена должна масштабироваться с эффектом.** Антипаттерн из практики: у Чибаку Тенсэй не было
  КД вообще, и при почти нулевой стоимости её можно было кастовать непрерывно. Дешёвая
  техника без КД = спам; дорогая с большим КД = скучная. Ищи середину.
* Проверяй цену **после** mastery и скилов: `masteryCost` + `SkillEffect.COST_REDUCTION`
  + `NarutoConfig.masteryCostReduction` могут свести стоимость к почти нулю. КД тоже
  уменьшается (`Mastery.reduceCooldown`, Six Paths ÷5).
* Для каналов/стоек считай стоимость **в тик** и полную стоимость цикла; для instant — цену
  за один каст и количество кастов в минуту.
* Отчёт `cooldown_report.py` помечает `SPAM?` (instant, КД ≤1 с, цена ≤20) и `SLOW?`
  (КД >15 с) — это повод задуматься, не автоматический баг.

### Прогрессия не должна быть плоской

Финальная сила техники зависит **не только** от числа её кастов. Продумай и явно опиши
связи до реализации:

* Техника Sharingan — от освоения самой техники **и** от прокачки Sharingan.
* Аматерасу — от Sharingan **и** от дыхания пламени (`fire_breath`); в коде это уже
  записано в `AbilityUnlocks.BASE_REQUIREMENTS` (`require("ability:amaterasu", "ability:fire_breath")`).
* Техника режима — от режима, узел дерева — от своей ветки, приём оружия — от самого оружия.

Зачем: перекрёстные зависимости заставляют игрока использовать несколько техник вместе и
не дают «одной лучшей технике, которая больше ничего не требует». Если техника полностью
самостоятельна — это не баг, но решение должно быть осознанным (базовые утилиты вроде
`leap` имеют право быть плоскими).

**Математика геймдизайна** (скрипт `mastery_report.py`):

* Кривая `Mastery`: `level = casts^e / (casts^e + halfway^e)`; `halfway ≈ 40` кастов,
  `exponent ≈ 2`, полный уровень 0.99; медленные техники получают `gain = cd/190`
  (`NORMAL_COOLDOWN_TICKS`), каналы — 1 кредит за 15 с, но общий `Mastery#PACE = 0.5` делит все
  начисления вдвое, то есть **1 каст за 30 с** удержания и 2 применения обычной техники на каст.
* Считай касты до 50/90/99%, время до 90% (`касты × время цикла`), реальную частоту
  (кастов в минуту) и цену **после** mastery/скилов.
* Сложи время прокачки всех техник — если сумма неподъёмна, пересмотри КД/цены/гейты.
* Проверь, что цена после скидок не становится «бесплатной» (антипаттерн Чибаку Тенсэй).

```powershell
.\.venv\Scripts\python.exe .opencode/skills/add-jutsu/scripts/mastery_report.py
```

Отчёт `tmp/mastery_report.md` показывает зависимости (`ability:*`, `skill:*`), техники с
плоской прогрессией и самые долгие по времени освоения.

## 1. Класс техники

Наследник `abilities/Ability.java` или общего предка (`AbstractDojutsuAbility`,
`AbstractBreathAbility`, `BreathCone`, простые стойки — `abilities/utility/`).

Обязательные абстрактные методы:

```java
public abstract ActivationType activationType();                                  // INSTANT | TOGGLE | CHANNELED
public abstract boolean handleCost(Player p, INinjaData d, int chargeAmount);    // сервер: цена/условия
public abstract void performServer(Player p, INinjaData d, int ticksActive);     // сервер: эффект
```

Полезные переопределения: `nature()` (`Nature.FIRE/WATER/...` — влияет на affinity), `noiseRadius()`
(≤0 = тихая), `canStartToggle(...)`, `logInChat()`, `castingSound()`, `isMenuControllable()`,
`canBeDisabledFromMenu()`, `Forms` для tap/hold-вариантов в меню, интерфейсы `Toggled`,
`Channeled`, `HandleEnded`, `Retoggle`, `Cooldown`.

* **Сервер — источник правды**: проверка в `handleCost`, эффект в `performServer`; клиент только
  шлёт `network/c2s/` пакет, сервер перепроверяет через `abilities/CastGate.java`.
* Цена **всегда** через `masteryCost(d, baseCost)` (иначе освоение не даёт скидку); КД — через
  `Ability.Cooldown#registerCooldown` (`Mastery.reduceCooldown`, у Six Paths ÷5).
* Касты: `recordMastery` в трёх путях пакетов; для каналов/накопления — `recordMasteryCredit`,
  а `recordMastery` оставить пустым (`MASTERY_CREDIT_PER_TICK = 1/(15*20)`).
* Стойку проверять только через `abilities/ToggleState.isActive(ninjaData, id)` — имеются два
  набора тогглов (аддон и база), прямой `contains` врёт.
* Шаблон — `abilities/jutsus/FireballJutsuAbility.java` (самая небольшая полная техника).

## 2. Регистрация

* `abilities/NarutoAbilities.java`:
  `public static final RegistryObject<FireballJutsuAbility> FIREBALL = ABILITY.register("fireball", FireballJutsuAbility::new);`
  (дефолтный реестр `narutoaddon:abilities`). `bridge/NarutoAddonAbilities.java` **сам**
  оборачивает каждую запись в `AbilityProxy` и регистрирует в базовом реестре — второй раз
  регистрировать не надо.
* Сущность/снаряд — `entity/jutsuprojectile/` + `entity/NarutoEntities.java` (`register(...)`,
  размеры, `clientTrackingRange`), рендер — `client/renderer/entity/...` + запись в
  `client/renderer/NarutoRenderEvents.java#entityRenderers`, модель — `client/model/...`,
  звук — `assets/narutoaddon/sounds.json`. Имя сущности — `entity.narutoaddon.<path>`.
* Пакеты: новый `network/c2s/` или `network/s2c/` класс **обязательно** зарегистрировать в
  `network/PacketHandler.java` (`registerMessage(id, ...)`); обработчик на сервере повторяет
  проверки `CastGate`.

## 3. Комбо — центральная таблица

* Источник правды — `abilities/ComboLayout.java`, массив `LAYOUT` строк `"<digits> <path>"`,
  например `"112 fireball"`. Цифры — коды клавиш 1/2/3, `112` = 1→1→2.
* `defaultCombo()` в классе — только fallback для меню/базы; чтобы получить актуальное значение,
  возвращай `ComboLayout.comboFor(ID, COMBO)` (как в `ByakuganAbility`).
* Варианты одной техники (клик/shift/удерживание) — `abilities/ComboGroup.java`:
  `group(combo, click, shift, hold)` + `require("technique", "mode")`; базовый мод видит
  один комбо-канал `ComboGroup.CARRIER`, выбор варианта делает `ComboModifierMixin`.
* `ComboLayout.validate()` вызывается в `NarutoAddonMod.commonSetup` и проверяет дубли,
  незарегистрированные техники, тройные повторы вне whitelist `{111,222,333}`, незаполненные
  короткие комбо (1–3 клавиши) и 5-клавишные комбо без 4-клавишного префикса.
* `NarutoAddonMod.commonSetup` переписывает базовый `COMBO_MAP` и пишет лог
  «Registered addon combos: N added, M overridden» — новые строки не должны случайно перекрыть
  базу. Буквы в UI считать из кода клавиши (`client/gui/JutsuScreen#keyLetter`), не через
  `Component.keybind` (зависит от раскладки).
* Обновить `notes/combos.md` и `notes/WEBChanges.md`, если раскладка видна игроку; при смене набора
  кейбиндов удалить `run/options.txt`.

## 4. Гейт доступа и дерево

* `abilities/AbilityUnlocks.java`: `unlockKey(id)` = `"ability:" + id.getPath()` — единственный
  источник ключа. Проверить `BASIC`, `SCROLL_ONLY`, `BASE_REQUIREMENTS` + `require(...)`;
  `isUnlocked(...)` вызывается и из пакета, и из `AbilityProxy`.
* `CastGate#allows` / `EyeRequirement` / `ComboRequirement`: если техника привязана к глазу или
  режиму, добавить `require(...)` — иначе строка останется видимой в меню при закрытом глазу.
* Узел дерева — скил `edit-skill-tree`: `unlock("<id>", ..., "ability:<path>", ...)` в
  `skills/Skill.java`; если секретная — ключ в `Skill.SCROLL_GATED` + свиток через
  `NarutoItems.createScroll(...)` и лут (скил `add-item`).
* Опция в `config/NarutoConfig.java`, если технику можно выключить: статическое поле, `define`,
  `loadVariables()`, ключ отказа `jutsu.fail.<tech>.disabled` в обоих lang-файлах.

## 5. Урон, состояние, эффекты

* Новый тип урона: ключ в `damagetypes/NarutoDamageTypes.java` (`create()` + `bootstrap()`)
  **и** JSON `src/main/resources/data/narutoaddon/damage_type/<name>.json`
  (`"message_id": "narutomod.<name>"`), плюс `death.attack.narutomod.<name>`(.player) в
  `en_us`/`ru_ru`; при необходимости теги `bypasses_armor/resistance/absorption/enchantments`.
  Без JSON сервер упадёт при первом попадании.
* Взрывы: фильтр союзников в `onExplosionDetonate` (вызывается до урона, тот же список).
* Техника сжигает HP → гасить ванильную регенерацию от еды через `LivingHealEvent`.
* **Синк (важно):** `@Sync` на полях `NinjaData` в действии не участвует — sekclib рефлексит
  `AddonNinjaData`. Клиенту-видимые поля добавлять в `serializeSyncNBT`/`deserializeSyncNBT`
  (`network/AddonDataSync.java`, полный снимок на логин + дельта каждые 10 тиков →
  `ClientboundAddonDataPacket`). Переживающее перезаход — `serializeNBT`/`deserializeNBT`,
  server-only — ни туда, ни сюда. См. `notes/data-sync.md`.
* Мирные эффекты/хуки — `events/<Name>Events.java` (урон, спавн, полёт, тултипы).
* Движение/невидимость: `noPhysics` сбрасывается в `Player#tick` — ставить флаги в
  `LivingTickEvent` на обеих сторонах; «прозрачность» требует своих `Phasing*`-миксинов.

## 5.5 Жизненный цикл, выделенный сервер, бой

### Выделенный сервер — жёсткий запрет

Классы `Ability`, `events/*`, `network/c2s|s2c` и сущности **не должны** импортировать
`net.minecraft.client.*`, `com.sekwah.narutoaddon.client.*`, `Minecraft.getInstance()` или
`LocalPlayer`. В дев-клиенте это работает, а на `run-server` падает `NoClassDefFoundError`.
Проверка — `client_import_scan.py` в `verify_all.py`; exceptions только в `client/` и
`mixin/client/`.

### Жизненный цикл игрока — всё должно завершаться

* **Смерть и респавн** (`PlayerEvent.Clone`, `event.isWasDeath()`): капабилити копируется через NBT,
  затем очищается всё заёмное (стойки, ауры, медитационные клоны), снимаются эффекты.
  Освоение при смерти теряет немного: 100 % → **5–15 %**, 50 % → **1–5 %**, <50 % → **0,5–3 %**
  (случайно, со всех техник сразу); при `keepInventory=true` сброса нет. Реализовано в
  `Mastery.applyDeathDecay` + `NinjaCapabilityHandler#playerClone`.
* **Смена измерения** (`PlayerEvent.Clone`, `isWasDeath()==false`): NBT копируется, но заёмные
  состояния тоже нужно заново отправить клиенту (размер, масштаб, фазовость).
* **Выход с сервера** (`PlayerLoggedOutEvent`): снять тогглы/каналы, выгнать призывы,
  развязать ссылки на игрока (`AbilityProxy::unregisterAdapter`).
* **Прерывание канала**: урон, стан, конец чакры, смена слота илиоружие должны вызывать
  `HandleEnded#handleAbilityEnded` (или эквивалентный путь в `AbilityProxy`), иначе техника «залипает».
  КД и мастерство при прерывании — по правилам самой техники.

### Гриферинг и цели

* Разрушение/поджог/затопление/мокутон блоков уважать `mobGriefing` и опцию аддона из
  `NarutoConfig`; не обходить геймрул.
* Не бить себя, союзников по команде (`isAlliedTo`), приручённых мобов и стойки для брони
  (`ArmorStand`); для взрывов фильтр в `onExplosionDetonate`, для снарядов — в момент попадания.
* Урон по союзникам из AoE отфитровывать до применения эффекта, а не после.

### Сущности и сохранение

* Долгоживущие снаряды/призывы: владелец по UUID, `addAdditionalSaveData`/`readAdditionalSaveData`
  (иначе после перезахода снаряд теряет владельца), таймаут жизни и снятие при смерти/выходе
  кастера. Поведение при выгрузке чанка — явно описано (удалить, заморозить или вернуть владельцу).
* Реестр сущности — `NarutoEntities`, рендер — `NarutoRenderEvents`, иначе на клиенте будет
  «пустое место» вместо сущности.

## 6. Язык и проверка

* Строки игроку — скил `naruto-lang`: `narutoaddon:<path>` (имя), `narutoaddon:<path>.desc`
  (описание), `jutsu.fail.*`, и оба lang-файла.
* Готовые утилиты: `tools/jutsu_index.py --layout` (сверка с центральной таблицей),
  `tools/combo_audit.py` (дубли/defaultCombo), плюс статические отчёты скила:
  ```powershell
  .\.venv\Scripts\python.exe .opencode/skills/add-jutsu/scripts/combo_report.py
  .\.venv\Scripts\python.exe .opencode/skills/add-jutsu/scripts/cooldown_report.py
  ```
  Отчёты — в `tmp/`, ничего не меняют в исходниках.
* Финальный чек-лист — `verify-naruto-change` (обязательно: меню прокачки, описания, комбо,
  сборка отдельным терминалом владельца).
