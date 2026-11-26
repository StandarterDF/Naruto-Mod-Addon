---
domain: assets-and-data
title: Ассеты, атласы и игровые данные
tags: [texture, atlas, json, loot, tags, datagen, worldgen]
signatures:
  - "missing texture"
  - "Couldn't load tag"
  - "Not all defined tags"
  - "No such file: models/item"
updated: 2026-11-23
---

## Инвариант

Текстуры-Modrinth-style лежат в legacy-папках `textures/items` и `textures/blocks`, а атлас объявляет
базовый jar — свой `assets/minecraft/atlases/blocks.json` завести нельзя. Датаген в сборке не
запускается, поэтому рецепты/лут/теги пишутся руками. Битый id в теге worldgen молча убивает
структуру, а отсутствующий JSON типа урона валит сервер при первом попадании.

## Симптом → Причина → Рецепт

| Симптом / строка в логе | Причина | Что делать |
| --- | --- | --- |
| Фиолетовая текстура предмета | Файл лежит в `textures/gui` или не в legacy-папке | Перенести в `textures/items|blocks`, спрайт `narutoaddon:items/<file>`; атлас даёт базовый jar |
| `Couldn't load tag [...]`, `Not all defined tags ... are present` | Тег ссылается на несуществующий id (например `#minecraft:is_plains`) | Исправить id, проверить лог после правки worldgen |
| Сервер падает при первом уроне | Ключ в `NarutoDamageTypes` без `data/narutoaddon/damage_type/<name>.json` | Добавить JSON с `message_id: narutomod.<name>` и ключи `death.attack.narutomod.*` в оба lang |
| Рецепт/лут не подхватился | Датаген не запускается при сборке | Править JSON в `src/main/resources/data/` руками |
| Структура стоит столбиком забором | `WorldGenRegion#setBlock` игнорирует флаги соединений | Задавать состояния в `world/FenceLine.java`; окна — `Blocks.GLASS` |
| Рельеф срезан вокруг постройки | `terrain_adaptation: beard_thin` | `none` и своя засыпка (`fillBelow` начинать ниже пола) |

## Общие правила профилактики

- Проверять JSON валидность и дубли ключей: `asset_registry_check.py`.
- Каждый `ITEMS.register("x")` → модель → текстура → креативная вкладка → два lang-ключа.
- Curios: `slots/*.json`, тег и обязательно `curios/entities/player.json`, иначе ноль слотов.
- `ItemStack` хранит count байтом — копии предметов клампить по 127.
