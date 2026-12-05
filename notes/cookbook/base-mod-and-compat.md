---
domain: base-mod-and-compat
title: Совместимость с базовым модом и Curios
tags: [base-mod, alias, instanceof, abilityproxy, curios, namespace]
signatures:
  - "instanceof is always false"
  - "Registered addon combos"
  - "no slots"
  - "ability registry"
  - "Failed to complete lifecycle event CONSTRUCT"
  - "Cowardly refusing to send event"
  - "ConcurrentModificationException"
  - "KeyMappingLookup.put"
  - "Cannot invoke \"net.minecraft.client.multiplayer.ClientPacketListener"
  - "SimpleChannel.sendToServer"
  - "PlayerInteractEvent.RightClickItem is canceled"
  - "LivingEntityUseItemEvent.Start is canceled"
updated: 2026-12-03
---

## Инвариант

Базовый мод владеет общими предметами, техниками, чакрой и реестром; аддон подключается через
`AbilityProxy` и алиасы. Алиас — это экземпляр **базового** класса, поэтому `instanceof <наш класс>`
для него всегда `false`. Общий namespace `narutomod:` и новый `narutoaddon:` намеренно различаются
в комбо, гейтах и дереве. Curios — soft dependency через рефлексию; слоты нужно не только объявить,
но и выдать сущности.

## Симптом → Причина → Рецепт

| Симптом / строка в логе | Причина | Что делать |
| --- | --- | --- |
| Бонус брони/маска не работают | Проверка `instanceof <наш класс>` для алиаса базы всегда false | Проверять оба класса или таблицу `ArmorBonuses` |
| Техника не кастуется по комбо | Комбо записано в `NarutoAbilities.COMBO_MAP`, а источник правды — `ComboLayout` | Добавить строку в `ComboLayout.LAYOUT`, `defaultCombo()` → `ComboLayout.comboFor(ID, COMBO)` |
| Базовое комбо перекрылось | `commonSetup` переписывает базовый `COMBO_MAP` | Смотреть лог «Registered addon combos: N added, M overridden», не занимать базовые комбо |
| Техника видна в меню при закрытом глазу | Нет `ComboGroup.require`/`EyeRequirement`, `AbilityUnlocks.BASE_REQUIREMENTS` | Добавить требование глаза/режима в гейт |
| Curios-панель пустая | Есть `slots/*.json`, но нет `entities/player.json` | Выдать слоты `necklace/charm/belt/chakra_seal` в `data/narutoaddon/curios/entities/player.json` |
| Refmap/SRG у Curios | Релизный jar переименован, dev — official | `tools/patch_curios_dev.py`, dev-jar подключается условно |
| Клиент падает на старте сразу после установки аддона: `Failed to complete lifecycle event CONSTRUCT`, куча `Cowardly refusing to send event ... to a broken mod state`, а в конце стек на `KeyMappingLookup.put` → `HashMap.computeIfAbsent` → `ConcurrentModificationException` | Это не аддон: Forge 47.4.x конструирует моды параллельно (`modloading-worker-N`), а `KeyMappingLookup` — обычный `HashMap`. Любой мод, создающий `KeyMapping` в конструкторе (например ars_elemental 0.6.8.0: `ClientEvents.<clinit>`), гонится с другим таким же модом и роняет весь CONSTRUCT. Дальнейшие NPE в BCLib/моделях — каскад, а не причина | Искать в логе **первый** `Failed to create mod instance` / `Caused by`, а не последний стек. Лечение без удаления модов: `config/fml.toml` → `maxThreads = 1` (последовательная загрузка модов); альтернатива — убрать/обновить мод, регистрирующий кейбинды в конструкторе |
| Клиент падает при выходе из мира: `NullPointerException: Cannot invoke ... ClientPacketListener` в `SimpleChannel.sendToServer` ← `PacketHandler.sendToServer` ← `NarutoAbilities.handleCharging` ← `NarutoKeyHandler.checkCharging` | Базовый `NarutoKeyHandler` ещё тикает в кадре между дисконнектом и меню; зажатая клавиша заряда просит отправить пакет, а Forge `SimpleChannel.sendToServer` дергает `Minecraft.getInstance().getConnection()` без проверки на null | Аддон глушит такие пакеты в `mixin/client/BasePacketHandlerSendGuardMixin` (HEAD `sendToServer`, `ci.cancel()` при `getConnection() == null`). Само поведение базы не меняется: пакет всё равно некому получать. Как обход без аддона — не держать клавишу заряда при выходе |
| Пилюлю нельзя съесть в паке с расой/диетой («можно только золотые яблоки и морковь»), хотя `alwaysEat()` и `use()` на месте | Мод-диета отменяет `PlayerInteractEvent.RightClickItem` (иногда и `RightClickBlock`) до вызова `Item#use`, либо отменяет `LivingEntityUseItemEvent.Start`; ещё вариант — прячет food properties, и `getUseDuration()` становится 0 | `AkimichiPillEvents` в `LOWEST`/`receiveCanceled` снимает отмену и сам вызывает `startUsingItem`, `getUseDuration`/`getUseAnimation` заданы в `AkimichiPillItem`/`MilitaryPillItem`, а `finishUsingItem` уменьшает стак, если ванильный `eat` заблокировали. Новую «съедобную» механику в паке лечить так же, а не полагаться на `canEat` |

## Общие правила профилактики

- Новое — под `narutoaddon:`, общее с базой — алиас на `com.sekwah.narutomod.*`; классы базы не копировать.
- Узел дерева хранится как `narutomod:<path>`, техника — `narutoaddon:<path>`: это нормально.
- `AbilityUnlocks.unlockKey` = `ability:<path>` — единственный источник ключа для `SkillTree.hasUnlock`.
- Все строки игроку — в `en_us`/`ru_ru`; namespace в ключе техники — `narutoaddon:` с двоеточием.
