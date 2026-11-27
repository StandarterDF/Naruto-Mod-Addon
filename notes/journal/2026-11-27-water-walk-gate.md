# 27.11.2026 — Water Walk: порог ATHLETICS снижен до трёх узлов

## Причина

Water Walk — базовая ситуативная мобильность, но для его unlock-узла требовался tier 2 ветки
ATHLETICS, то есть **14 купленных узлов ветки**. Для способности ходить по воде это избыточное
ограничение: новому персонажу приходилось развивать почти половину ATHLETICS ради утилиты, не
требующей босса, свитка или глаза. Владелец утвердил ранний доступ: Water Walk должен требовать
tier 1, а первый порог ATHLETICS — ровно 3 узла.

## Что изменено

| Параметр | Было | Стало |
| --- | --- | --- |
| `SkillBranchTiers` для `agility_water_walk` | tier 2 | tier 1 |
| Первый порог ATHLETICS | 7 узлов | 3 узла |
| Пороги ATHLETICS tier 1..5 | 7 / 14 / 21 / 28 / 35 | 3 / 14 / 21 / 28 / 35 |
| Минимум купленных узлов ATHLETICS для Water Walk | 14 | 3 |

Число 3 означает **количество купленных узлов ветки, а не стоимость в очках**. Узел `endurance`
остаётся корнем ATHLETICS и общим прямым предком Water Walk, поэтому он уже даёт один узел в счётчике.
После покупки `endurance` и любых двух доступных узлов ATHLETICS счётчик достигает 3, ветка получает
tier 1, и `agility_water_walk` можно купить за его прежние 21 очко. Полная стоимость маршрута зависит
от выбранных дополнительных узлов; она не стала равна трём очкам.

Порог tier 2 оставлен равным 14, поэтому `agility_shunshin` и другие tier 2-требования не изменились.
Побочный эффект нового общего порога: другие tier 1-узлы ATHLETICS (`agility_jump`,
`agility_beast_carry`) тоже становятся доступны после 3 узлов вместо 7. Это ожидаемое следствие
снижения первого порога всей ветки, а не отдельное изменение Water Walk.

Синхронизированы документы:

- `notes/research/progression/branch-gating.md` — таблица порогов и tier Water Walk;
- `notes/research/mode-balance/acquisition_table.md` — стоимость получения и пояснение порядка сложности.

## Что не менялось

- `Skill.java` не редактировался: `agility_water_walk` остаётся unlock-узлом ATHLETICS с ценой 21,
  прямым предком `endurance` и ключом `ability:water_walk`.
- Корень `endurance` остаётся стоимостью 12.
- Поведение Water Walk, расход чакры, комбо, локализация и пороги остальных уровней ATHLETICS.
- Строка `narutoaddon:water_walk` в `progression-plan.md`: её число 1 — оценка сложности, не branch tier.

## Проверка

- `.\.venv\Scripts\python.exe tools\verify_branch_gating.py`: **exit 0**;
  `OK: 193 unlock nodes, 361 total nodes; thresholds and reachability pass`.
- `.\.venv\Scripts\python.exe .opencode\skills\verify-naruto-change\scripts\verify_all.py`:
  **exit 0**, все 10 проверок PASS, включая `branch_gating`.
- `tmp/javac_eyeplate.args` скопирован в `tmp/javac_branch.args`; заменён только каталог вывода
  на `tmp/javac_branch`. `javac '@tmp\javac_branch.args'` на JDK 17: **exit 0**; только заметки
  об использовании deprecated API и unchecked/unsafe операций.
- `git diff --check`: **exit 0**; только существующие CRLF-warnings, ошибок пробелов нет.
- Повторный поиск по `notes/` не нашёл tier 2 / 14 узлов ATHLETICS для Water Walk.

Gradle и игра не запускались.

## Осталось проверить в игре

На новом персонаже с `branchNodeGatingEnabled = true` и `hardProgressionEnabled = true`:

1. После покупки `endurance` и одного дополнительного узла ATHLETICS Water Walk ещё заблокирован:
   куплено 2 узла, tier 1 не достигнут.
2. После покупки любого второго доступного дополнительного узла ATHLETICS появляется tier 1 и
   Water Walk можно купить при наличии 21 очка и купленного `endurance`.
3. Уже выученный Water Walk не исчезает; серверная проверка покупки и отображение lock reason
   в дереве скилов используют новый порог 3.
