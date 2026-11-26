# achievements/ — система достижений (advancements) аддона

Исследование и дизайн системы достижений (advancements) аддона Naruto. Все документы —
**только исследование/план**; Java и ресурсы не изменялись.

## Краткая сводка текущей системы

Текущая система достижений (`current-system.md`) компактна:
- Все достижения лежат в `data/narutoaddon/advancements/`: **22 файла** — 12 в `advancements/ninja/`
  и 10 в `advancements/recipes/weapons/`.
- Собственная вкладка: `narutoaddon:ninja` (корень `narutoaddon:ninja/root`). Рецептные достижения
  привязаны к `minecraft:recipes/root` и не имеют блока `display` — служат только для
  автозазблокировки рецептов.
- Пользовательский триггерный слой: `triggers/NarutoTriggers.java` регистрирует 5 триггеров
  (`jutsu_cast`, `scroll_found`, `mastery`, `ninja_awakened`, `ninja_rank`); обёртка вызовов —
  `triggers/NarutoAdvancements.java`.
- Награды только `recipes` (XP/функции/команды отсутствуют). Все достижения имеют
  `show_toast/announce_to_chat: true`, `hidden: false`.
- Конфиг `NarutoConfig.ninjaRanksEnabled` полностью отключает лестницу рангов и достижения
  `chunin`/`jonin`/`s_rank`.
- Покрытие узкое: пробуждение ниндзя, первый каст, 4 конкретные техники, первый свиток,
  пороги освоения 25%/80%, ранги и 10 recipe-advancements. Додзюцу, режимы тела, трансформации,
  стойки, клоны, Камуи, элементальные дыхания, предметы/крафт, мир/генерация, социальные системы
  — без выделенных достижений.

## Индекс документов

| Файл | Назначение |
|---|---|
| [`current-system.md`](current-system.md) | Текущее состояние системы достижений: каталог, триггеры, точки вызова, команды, пробелы. |
| [`design.md`](design.md) | Дизайн расширенной системы достижений. |
| [`implementation.md`](implementation.md) | Архитектура и план реализации. |
| [`proposals.md`](proposals.md) | Консолидированный план: 6 вкладок, ~96 достижений, фазы A–D. |

## Быстрые входы

- Хотите понять **что есть сейчас** — [`current-system.md`](current-system.md).
- Хотите **дизайн расширения** — [`design.md`](design.md).
- Хотите **архитектуру/план реализации** — [`implementation.md`](implementation.md).
- Хотите **консолидированный план с фазами** — [`proposals.md`](proposals.md).

## Связанные материалы

- `notes/research/README.md` — общий индекс исследовательских материалов.
- `src/main/resources/data/narutoaddon/advancements/` — сами JSON достижений.
- `src/main/java/com/sekwah/narutoaddon/triggers/` — пользовательские триггеры.
