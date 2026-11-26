---
name: naruto-lang
description: Добавить или проверить строки игроку в аддоне Naruto — названия и описания техник, предметов и узлов дерева скилов, подсказки, сообщения о касте и ошибках. Использовать, когда просят «добавить описание техники/предмета/скила», «перевести на русский», «проверить lang», «почему в меню нет описания».
---

# Описания и локализация

Все пути ниже — от корня репозитория. Правило проекта: **строка игроку только через lang**,
хардкод в Java не оставлять. Файлы: `src/main/resources/assets/narutoaddon/lang/en_us.json`
и `ru_ru.json` (наборы ключей обязательно одинаковые).

## Формат ключей (не выдумывай новый префикс!)

| Что | Ключ | Пример |
| --- | --- | --- |
| Имя техники | **`narutoaddon:<path>`** — с двоеточием, не точка! | `"narutoaddon:fireball"` |
| Описание техники | `narutoaddon:<path>.desc` | `"narutoaddon:shadow_grab.desc"` |
| Узел дерева | `naruto.skill.<path>.name` / `.desc` | `"naruto.skill.elem_fire.desc"` |
| Предмет | `item.narutoaddon.<path>` + суффиксы `.desc/.tooltip/.charge/.uses/...` | `"item.narutoaddon.bone_blade.charges"` |
| Алиас базы | `item.narutomod.<path>` | `"item.narutomod.kunai"` |
| Блок/сущность | `block.narutoaddon.<path>`, `entity.narutoaddon.<path>` | |
| Смерть от типа урона | `death.attack.narutomod.<name>` и `.player` | |
| Каст/отказ/КД | `jutsu.cast`, `jutsu.channel.start`, `jutsu.toggle.enabled`, `jutsu.fail.notenoughchakra`, `jutsu.fail.<tech>.disabled` | |
| Меню техник | `naruto.gui.jutsu.*` (title, category.*, modifier.*, hint.*, locked_suffix, skilltree) | |
| Меню прокачки | `naruto.gui.skill.*` (title, points, xp, buy, cost, locked, scroll, branch.*, section.*) | |
| Ветки/секции | `naruto.gui.skill.branch.<lowercase>`, `naruto.gui.skill.section.<lowercase>` | |
| Кейбинды | `naruto.keys.key1/2/3`, `naruto.keys.jutsu_menu` | |

## Кто что читает

* `client/gui/JutsuScreen.java`: имя = `Component.translatable(id.toString())`, описание
  `descriptionOf(id)` пробует `<ns>:<path>.desc`, затем `narutomod:<path>.desc`, затем
  `descriptionKey()` узла дерева. То есть можно дать своё описание или унаследовать от скила.
  Категории — `naruto.gui.jutsu.category.<name>`, сортировка — `ORDER_OVERRIDES` по path.
* `client/gui/SkillTreeScreen.java`: `NODE_NAME[i]` из `skill.nameKey()`, тултип показывает имя,
  ветку, `descriptionKey()`, строки locked/scroll/poor/cost. «Меню прокачки» — это именно этот
  экран (кнопка `naruto.gui.jutsu.skilltree` в JutsuScreen), а не список техник.
* `events/ItemTooltips.java`: инъекция tooltip-строк предметов.

## Правила

* `Component.translatable("key")` в коде, не литерал. Исключение — технические константы
  (registry ids, ключи NBT, лог разработчику).
* Буквы комбо считать из кода клавиши (`JutsuScreen#keyLetter`), не через
  `Component.keybind` — тот зависит от раскладки.
* Если описание меняет число/механику, описанную на сайте — пункт в `notes/WEBChanges.md`;
  `docs/` не трогать.

## Быстрая проверка (скрипт)

```powershell
.\.venv\Scripts\python.exe .opencode/skills/naruto-lang/scripts/check_lang.py
```

Скрипт (только чтение, отчёт в `tmp/lang_report.md`):
- сравнивает наборы ключей `en_us`/`ru_ru`, показывает пропуски с каждой стороны;
- находит техника/предметы/скилы без `.desc`-строки и одинаковые EN/RU значения (кандидаты
  на непереведённое);
- эвристически ищет в `.java` литералы, похожие на сообщения игроку
  (`Component.literal("...")`, `displayClientMessage` с текстом) — список filepath:line на
  ручную проверку.

## Связи

Новый узел → `edit-skill-tree`, затем этот скил; новая техника → `add-jutsu`; новый предмет →
`add-item`. В конце всегда `verify-naruto-change`.
