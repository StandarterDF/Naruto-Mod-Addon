---
name: edit-skill-tree
description: Править игровое дерево скилов аддона Naruto — узлы, ветки, стоимость, prerequisites, ключи ability:<path>, свитки, отображение в SkillTreeScreen. Использовать, когда просят «добавить скил», «поправить меню прокачки», «связать технику с деревом», «посчитать баланс очков», «проверить скил через skilltree_preview».
---

# Меню прокачки (дерево скилов)

Все пути ниже — от корня репозитория. «Меню прокачки» = `client/gui/SkillTreeScreen.java`,
открывается кнопкой `naruto.gui.jutsu.skilltree` из `JutsuScreen` — это не список техник.

## Когда вызывать

* Новая техника должна быть доступна через дерево: ключ `ability:<path>` из
  `abilities/AbilityUnlocks.java#unlockKey` (единая точка правды) + узел в дереве.
* Правка стоимости, prerequisites, координат или ветки существующего узла.
* Секретная техника: узел требует свиток — `Skill.SCROLL_GATED` + предмет из скила `add-item`.

Перед правкой: `notes/skills.md` (правила дерева), `notes/combos.md` (если скил открывает
технику с комбо). Если стоимость/порядок ветки или эффект не заданы — **уточни у пользователя**
вместо того чтобы подбирать числа самому.

Баланс узла: прокачка не должна быть плоской. Узел должен усиливать технику **в связке** с
другими системами (глаз, стихия, режим, оружие), чтобы игрок комбинировал техники, а не
выбирал одну «лучшую». Считай стоимость цепочки и суммарные очки через `tree_report.py`;
слишком длинная или слишком дешёвая ветка — повод пересмотреть дизайн.

## Единственный безопасный путь

```powershell
.\.venv\Scripts\python.exe tools/skilltree_preview.py --serve --open  # редактор в браузере
.\.venv\Scripts\python.exe tools/skilltree_preview.py --check         # линтер, exit 1 при проблемах
.\.venv\Scripts\python.exe tools/skilltree_preview.py --apply         # писать правки обратно
```

Браузер сохраняет `tmp/skilltree-edits.json`; `--apply` переписывает `Skill.java` и оба
lang-файла, бэкапы — в `tmp/backup/`. Порядок: правки → `--check` → `--apply` → сборка.
Линтер ловит дубли ячеек и путей, неизвестные prerequisites, межветковые связи, отсутствие
или дубли центра ветки, связи длиннее 2 шагов (4 от центра), недостижимые узлы, технику на
технике (нужен пассивный узел-«подводка»), дубли/пустые unlock keys и пустые lang-ключи.
**Не** обходи линтер отключением проверки.

## Файлы

| Файл | Роль |
| --- | --- |
| `skills/Skill.java` | таблица узлов: `node(...)` для статов, `unlock(...)` для техник/механик; `SCROLL_GATED` |
| `skills/SkillTree.java` | индексы `BY_PATH`/`BY_UNLOCK`/`PREREQUISITES`; неизвестный prerequisite = `IllegalStateException` на старте |
| `skills/SkillBranch.java`, `SkillSection.java`, `SkillEffect.java`, `SkillPoints.java` | ветки, секции, эффекты, очки (`XP_PER_POINT = 10`) |
| `abilities/AbilityUnlocks.java` | `ability:<path>`, `isUnlocked` через `SkillTree.hasUnlock` |
| `network/c2s/ServerUnlockSkillPacket.java`, `ServerBuySkillPointsPacket.java` | серверная проверка и покупка |
| `capabilities/skills/SkillData.java` | выученные узлы и очки, NBT + снимок клиенту |
| `client/gui/SkillTreeScreen.java` | сам экран; `NODES = Skill.all()` — отдельной таблицы нет |
| `lang/en_us.json`, `ru_ru.json` | `naruto.skill.<path>.name/.desc`, `naruto.gui.skill.*` |

## Чек-лист нового узла

- [ ] Id уникален, не пустой; узел в своей ветке/секции; связи только внутри ветки, центральная
      ячейка ветки без prerequisites и только одна.
- [ ] `unlock(..., "ability:<path>", ...)` совпадает с путём регистрации в
      `abilities/NarutoAbilities.java`; namespace'ы разные намеренно: узел = `narutomod:<path>`,
      техника = `narutoaddon:<path>`.
- [ ] Связи ≤2 шагов (4 от центра), между двумя техниками — пассивный узел, цепочка
      достижима от центра; стоимость вписывается в доступные очки (`SkillPoints`).
- [ ] Если секретная техника — ключ в `Skill.SCROLL_GATED` и предмет-свиток существует.
- [ ] Эффект узла (`SkillEffect`) реально применяется; `ServerUnlockSkillPacket` проверяет
     очки и prerequisites; сброс/перезаход не оставляет висячих разблокировок.
- [ ] Ключи `naruto.skill.<path>.name` и `.desc` добавлены в **оба** lang-файла и видны в
      `SkillTreeScreen` (скил `naruto-lang`).
- [ ] `--check` проходит; после `--apply` — `git diff` по `skills/` и `lang/`.

## Баланс (статический отчёт)

```powershell
.\.venv\Scripts\python.exe .opencode/skills/edit-skill-tree/scripts/tree_report.py
```

Собирает по `Skill.java`: всего узлов и по веткам, суммарную и максимальную стоимость цепочки,
висячие prerequisites, дубли id и ячеек, unlock-ключи без `ability:`/`worker:`, узлы без
перевода, очковый «бюджет» ветки. Отчёт — `tmp/skill_tree_report.md`; игра не запускается.

## В конце

`verify-naruto-change` — отдельно проверяет меню прокачки как видимое игроку (имена, описания,
иконки, стоимость, реальная разблокировка).
