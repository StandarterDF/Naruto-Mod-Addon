---
name: add-item
description: Добавить новый предмет в аддон Naruto — регистрация в NarutoItems, алиас на базу или свой класс, текстура/модель, креативная вкладка, рецепты и лут, Curios-слот, описание и tooltip. Использовать, когда просят «добавить предмет/меч/оружие/броню/свиток», «сделать item X», «проверить иконку предмета».
---

# Новый предмет

Все пути ниже — от корня репозитория. Перед началом — `notes/techniques.md` и раздел про
текстуры в `AGENTS.md`.

## 0. Решение до написания кода

1. **Алиас или новый предмет?** Если предмет есть в базовом моде — использовать
   `com.sekwah.narutomod.item.NarutoItems.<X>` через алиас в `item/NarutoItems.java`
   (уже 22 таких поля: кунай, сюрикен, сенбон, повязки, жилеты, маски, катана и т.д.).
   Аддон **не копирует** классы базы. Алиас — экземпляр базового класса:
   `instanceof <наш класс>` для него всегда `false`; бонусы брони/скрытие имени под маской
   проверять по обоим классам или через таблицу `ArmorBonuses`.
2. **Класс**: `item/` (общие), `item/weapons/`, `item/armor/`. Паттерны — `NinjaTier`
   (`GREAT_SWORD`, `JASHIN`, `KATANA`), `ComboSwordItem`, `TechniqueSwordItem`,
   `SamehadaItem`, `KibaItem`, `NuibariItem`, `KabutowariItem`, `HidanScytheItem`.
   Поведение в руке/бою — в соответствующих `events/*Events.java` (`ComboSwordEvents`,
   `KibaEvents`, `NuibariEvents`, `KabutowariEvents`, `NarutoArmorEvents`, `ItemTooltips`).
3. **Баланс до реализации**: если не заданы урон/прочность/тир/размер стака/рецепт — уточни у
   пользователя. Предмет не должен быть строго лучше аналога без причины; цена крафта и лут
   должны соответствовать силе. Продумай, как предмет включается в прокачку техник
   (оружие усиливает приём, броня — стиль, свиток открывает технику).
4. **Свиток для дерева скилов**: `NarutoItems.createScroll(knowledge, base, pool...)` создаёт
   `scroll_<knowledge>`; id должен совпадать с ключом в `Skill.SCROLL_GATED` (скил
   `edit-skill-tree`), плюс лут-таблица/модификатор.

## 1. Регистрация

* `item/NarutoItems.java`: `ITEMS.register("<path>", () -> new XItem(new Item.Properties()...))`,
  namespace `narutoaddon:`. `stacksTo`, `craftRemainder`, `food(...)` — по образцу соседей.
* **Креативная вкладка**: добавить `acceptOwn(event, <ITEM>.get())` в
  `item/NarutoCreativeTabs.java` (использует базовые вкладки `NINJA_WEAPONS`, `NINJA_ARMOR`,
  `HEADBANDS`, `NINJA_MATERIALS` и ванильные) — без этого предмета не найти.
* Сущность-предмет — `entity/item/` + `entity/NarutoEntities.java`; обычный снаряд —
  `entity/projectile/` (не путать с `entity/jutsuprojectile/` — временные сущности техник).
* Броня: бонусы `new NarutoArmorItem.Bonus(chakra, armor, regen)` и регистрация в
  `registerArmorBonuses()` (для алиасов базы — обязательно).
* Клиентские item-проперти (компас и т.п.) — `client/NarutoClientItems.java`;
  dispense-поведение — `item/NarutoDispenseItemBehavior.java`.

## 2. Текстура, модель, иконка

* Текстура — **только** в легаси-папки `src/main/resources/assets/narutoaddon/textures/items/`
  (или `blocks/`). Атлас даёт базовый jar (`assets/minecraft/atlases/blocks.json` с
  `directory`-источниками `items`/`blocks`), поэтому `narutoaddon:items/<file>` =
  `assets/narutoaddon/textures/items/<file>.png`. Свой `assets/minecraft/atlases/blocks.json`
  **не** создавать; `textures/gui` в атлас не попадает → фиолетовый «missing texture».
* Модель — `assets/narutoaddon/models/item/<id>.json`
  (`{"parent":"item/generated","textures":{"layer0":"narutoaddon:items/<file>"}}`).
  Специализированные модели — `client/model/item/`, `textures/items/weapons/model/`,
  `textures/models/armor/`.
* Curios: `data/narutoaddon/curios/slots/<slot>.json` (иконка по legacy-пути,
  `validators: ["curios:tag"]`), тег `data/curios/tags/items/<slot>.json` и обязательно
  `data/narutoaddon/curios/entities/player.json` — без назначения у игрока ноль слотов.
  Совместимость — `compat/CuriosCompat.java` (рефлексия, soft dependency).
* `ItemStack` пишет count байтом: копии клампить до 127; походный сундук хранит количества
  отдельно.

## 3. Данные

* Рецепты, лут-таблицы/модификаторы, теги, продвижения — **руками** в
  `src/main/resources/data/`; датаген (`src/main/java/.../datagen/`) при сборке не запускается.
* Проверить JSON и лог: `Couldn't load tag`, `Not all defined tags ... are present` —
  несуществующий id в теге молча убивает объект.

## 4. Описание

* Имя `item.narutoaddon.<path>`; детали — суффиксы `.desc`, `.tooltip`, `.charge`, `.uses`,
  `.bound` (пример: `item.narutoaddon.halo_hurricane_shuriken.blade/.throw/.uses`).
  Для алиаса базы — `item.narutomod.<path>` (дублируется в нашем lang). Тултипы инъектируются
  в `events/ItemTooltips.java`. Оба файла — `en_us.json` и `ru_ru.json`, наборы ключей равны.
* Статический сборщик описаний (чтобы выдержать стиль):
  ```powershell
  .\.venv\Scripts\python.exe .opencode/skills/add-item/scripts/describe_items.py --kind sword
  .\.venv\Scripts\python.exe .opencode/skills/add-item/scripts/describe_items.py
  ```
  `--kind sword|armor|scroll` фильтрует; отчёт — `tmp/item_descriptions.md`.

## 4.5 Сервер, жизненный цикл, бой

* **Выделенный сервер**: классы предметов, `events/*` и реестры не импортируют
  `net.minecraft.client.*`, `com.sekwah.narutoaddon.client.*`, `Minecraft.getInstance()`,
  `LocalPlayer` — иначе dev-клиент работает, а `run-server` падает `NoClassDefFoundError`.
* Сущности предметов/снаряды: владелец по UUID, `addAdditionalSaveData`/`readAdditionalSaveData`,
  таймаут, снятие при смерти/выходе кастера и описанное поведение при выгрузке чанка.
* Урон и эффекты: не бить себя, союзников (`isAlliedTo`), приручённых мобов и `ArmorStand`;
  разрушение блоков уважать `mobGriefing` и настройки `NarutoConfig`.
* Предмет, меняющий состояние игрока (стойка, заряд), должен снимать его в
  `PlayerLoggedOutEvent` и при `PlayerEvent.Clone` со смертью.

## 5. В конце

Скил `verify-naruto-change`: алиас vs свой класс, иконка, вкладка, рецепт, lang-пара,
сборка (владелец запускает отдельным терминалом `.\gradlew.bat build --offline`),
`docs/` не тронут (только `notes/WEBChanges.md`).
