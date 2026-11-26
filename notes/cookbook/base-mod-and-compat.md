---
domain: base-mod-and-compat
title: Совместимость с базовым модом и Curios
tags: [base-mod, alias, instanceof, abilityproxy, curios, namespace]
signatures:
  - "instanceof is always false"
  - "Registered addon combos"
  - "no slots"
  - "ability registry"
updated: 2026-11-23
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

## Общие правила профилактики

- Новое — под `narutoaddon:`, общее с базой — алиас на `com.sekwah.narutomod.*`; классы базы не копировать.
- Узел дерева хранится как `narutomod:<path>`, техника — `narutoaddon:<path>`: это нормально.
- `AbilityUnlocks.unlockKey` = `ability:<path>` — единственный источник ключа для `SkillTree.hasUnlock`.
- Все строки игроку — в `en_us`/`ru_ru`; namespace в ключе техники — `narutoaddon:` с двоеточием.
