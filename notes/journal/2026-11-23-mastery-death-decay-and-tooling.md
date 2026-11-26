# 2026-11-23 — сброс освоения при смерти и инструменты проверки

## Механика

* Вернул штраф за смерть, но мягкий и случайный. `Mastery.applyDeathDecay(ninjaData, random)`
  проходит по **всем** записям `MasteryData.getCasts()` и уменьшает не число кастов напрямую,
  а уровень бара: целевой уровень инвертируется обратно в касты через `castsForLevel`.
* Диапазоны: ≥50 % освоения — от 1–5 % на границе до 5–15 % на полном (линейная интерполяция),
  <50 % — 0,5–3 %. Дробный `credit` не трогается.
* Вызов — в `NinjaCapabilityHandler#playerClone` под `event.isWasDeath()` **после** копирования NBT.
  При `keepInventory=true` вызова нет. Смена измерения (`isWasDeath()==false`) освоение не трогает.
* Обновлены `AGENTS.md`, `notes/progression.md`, `notes/WEBChanges.md` (очередь на сайте) и скил
  `add-jutsu` (раздел про жизненный цикл).

## Скилы и утилиты

* Новые скилы: `add-jutsu`, `add-item`, `edit-skill-tree`, `naruto-lang`, `error-cookbook`;
  `verify-naruto-change` урезан до одного статического гейта `verify_all.py` плюс ручные проверки.
* `name:` во frontmatter всех скилов приведён к id папки.
* Статические утилиты печатают `ERROR:`/`WARN:` в stdout и возвращают ненулевой код на жёстких
  ошибках. Добавлены `efficiency_report.py`, `scroll_economy.py`, `combo_ergonomics.py`,
  `client_import_scan.py`, `asset_registry_check.py`, `verify_all.py`, `cookbook_tool.py`;
  `tree_report.py` теперь переводит очки в уровни ванильного XP.
* `notes/cookbook/` — 4 стартовые главы и генерируемый `INDEX.md`; новая глава только для нового
  класса проблем.

## Известные состояния гейта

`verify_all.py` на текущем дереве: `check_lang`, `combos`, `assets` — PASS; `skill_tree` — FAIL
(22 уже существующих нарушения линтера «техника на технике»/длинные связи); `client_imports` —
FAIL (7 унаследованных клиентских импортов: `anims/PlayerAnimHandler`, `capabilities/size/EntitySize`,
`config/NarutoConfig`, `item/armor/NarutoArmorItem`). Проверки **не ослаблены** — это отдельные
задачи, не связанные с этой правкой.
